const SENSITIVE_NAME_RE = /password|secret|credential|apikey|auth_version/i;

export function parseMetricTagFilters(rawTagParam) {
  if (rawTagParam === undefined || rawTagParam === null) {
    return [];
  }
  const list = Array.isArray(rawTagParam) ? rawTagParam : [rawTagParam];
  const filters = [];
  for (const entry of list) {
    if (typeof entry !== 'string') continue;
    const trimmed = entry.trim();
    if (!trimmed) continue;
    const colonIdx = trimmed.indexOf(':');
    if (colonIdx <= 0) {
      filters.push({ key: trimmed, value: '' });
    } else {
      filters.push({
        key: trimmed.slice(0, colonIdx),
        value: trimmed.slice(colonIdx + 1)
      });
    }
  }
  return filters;
}

export function createMetricsRegistry() {
  const httpStats = new Map();

  const runtimeGauges = new Map([
    [
      'process.uptime',
      {
        name: 'process.uptime',
        description: 'The uptime of the Node.js process',
        baseUnit: 'seconds',
        sample: () => Number(process.uptime().toFixed(3))
      }
    ],
    [
      'process.memory.rss',
      {
        name: 'process.memory.rss',
        description: 'Resident set size memory of the Node.js process',
        baseUnit: 'bytes',
        sample: () => process.memoryUsage().rss
      }
    ],
    [
      'nodejs.memory.heap.used',
      {
        name: 'nodejs.memory.heap.used',
        description: 'The amount of heap memory used',
        baseUnit: 'bytes',
        sample: () => process.memoryUsage().heapUsed
      }
    ],
    [
      'nodejs.memory.heap.total',
      {
        name: 'nodejs.memory.heap.total',
        description: 'The total size of the V8 allocated heap',
        baseUnit: 'bytes',
        sample: () => process.memoryUsage().heapTotal
      }
    ],
    [
      'process.cpu.user.seconds',
      {
        name: 'process.cpu.user.seconds',
        description: 'Total user CPU time spent by the Node.js process',
        baseUnit: 'seconds',
        sample: () => Number((process.cpuUsage().user / 1e6).toFixed(6))
      }
    ],
    [
      'process.cpu.system.seconds',
      {
        name: 'process.cpu.system.seconds',
        description: 'Total system CPU time spent by the Node.js process',
        baseUnit: 'seconds',
        sample: () => Number((process.cpuUsage().system / 1e6).toFixed(6))
      }
    ]
  ]);

  function recordHttpRequest({ method, status, durationMs }) {
    const cleanMethod = String(method || 'GET').toUpperCase();
    const cleanStatus = String(status || 200);
    const key = `${cleanMethod}|${cleanStatus}`;
    const existing = httpStats.get(key) || {
      method: cleanMethod,
      status: cleanStatus,
      count: 0,
      totalSeconds: 0,
      maxSeconds: 0
    };
    const sec = Math.max(0, Number(durationMs || 0) / 1000);
    existing.count += 1;
    existing.totalSeconds += sec;
    if (sec > existing.maxSeconds) {
      existing.maxSeconds = sec;
    }
    httpStats.set(key, existing);
  }

  function getMetricNames() {
    const names = [...runtimeGauges.keys()];
    if (httpStats.size > 0) {
      names.push('http.server.requests');
    }
    return names.filter((n) => !SENSITIVE_NAME_RE.test(n)).sort();
  }

  function getMetric(metricName, tagFilters = []) {
    if (typeof metricName !== 'string' || metricName.trim().length === 0) {
      return null;
    }
    const normalized = metricName.trim();
    if (SENSITIVE_NAME_RE.test(normalized)) {
      return null;
    }

    const gauge = runtimeGauges.get(normalized);
    if (gauge) {
      if (tagFilters.length > 0) {
        return null;
      }
      return {
        name: gauge.name,
        description: gauge.description,
        baseUnit: gauge.baseUnit,
        measurements: [{ statistic: 'VALUE', value: gauge.sample() }],
        availableTags: []
      };
    }

    if (normalized === 'http.server.requests') {
      if (httpStats.size === 0) {
        return null;
      }

      const buckets = [...httpStats.values()].filter((bucket) =>
        tagFilters.every(
          (f) =>
            (f.key === 'method' && bucket.method === f.value) ||
            (f.key === 'status' && bucket.status === f.value)
        )
      );
      if (buckets.length === 0) {
        return null;
      }

      let count = 0;
      let totalSeconds = 0;
      let maxSeconds = 0;
      const methods = new Set();
      const statuses = new Set();

      for (const b of buckets) {
        count += b.count;
        totalSeconds += b.totalSeconds;
        if (b.maxSeconds > maxSeconds) {
          maxSeconds = b.maxSeconds;
        }
        methods.add(b.method);
        statuses.add(b.status);
      }

      return {
        name: 'http.server.requests',
        description: 'HTTP requests handled by Express server',
        baseUnit: 'seconds',
        measurements: [
          { statistic: 'COUNT', value: count },
          { statistic: 'TOTAL_TIME', value: Number(totalSeconds.toFixed(6)) },
          { statistic: 'MAX', value: Number(maxSeconds.toFixed(6)) }
        ],
        availableTags: [
          { tag: 'method', values: [...methods].sort() },
          { tag: 'status', values: [...statuses].sort() }
        ]
      };
    }

    return null;
  }

  return {
    recordHttpRequest,
    getMetricNames,
    getMetric
  };
}

export function createHttpMetricsMiddleware(metricsRegistry) {
  return (req, res, next) => {
    if (!metricsRegistry) {
      return next();
    }
    const startNs = process.hrtime.bigint();
    res.on('finish', () => {
      const durationMs = Number(process.hrtime.bigint() - startNs) / 1e6;
      metricsRegistry.recordHttpRequest({
        method: req.method,
        status: res.statusCode,
        durationMs
      });
    });
    return next();
  };
}
