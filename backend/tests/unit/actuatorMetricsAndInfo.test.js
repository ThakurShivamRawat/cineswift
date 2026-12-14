import { describe, expect, it } from 'vitest';
import {
  createMetricsRegistry,
  parseMetricTagFilters
} from '../../src/modules/actuator/metricsRegistry.js';

describe('Actuator Metrics Registry & Tag Filter Unit Tests', () => {
  it('registers counters/timers, records http requests, and returns sorted metric names without sensitive leaks', () => {
    const registry = createMetricsRegistry();
    registry.recordHttpRequest({ method: 'GET', status: 200, durationMs: 12.5 });

    const names = registry.getMetricNames();
    expect(names).toEqual([...names].sort());
    expect(names).toContain('process.uptime');
    expect(names).toContain('http.server.requests');

    const serialized = names.join(',').toLowerCase();
    expect(serialized).not.toMatch(/password|secret|credential|apikey|auth_version/);

    const uptime = registry.getMetric('process.uptime');
    expect(uptime).toMatchObject({
      name: 'process.uptime',
      baseUnit: 'seconds'
    });
    expect(uptime.measurements[0].statistic).toBe('VALUE');
    expect(uptime.measurements[0].value).toBeGreaterThanOrEqual(0);
  });

  it('returns null for unavailable metric names or unmatched tag filters', () => {
    const registry = createMetricsRegistry();
    expect(registry.getMetric('does.not.exist')).toBeNull();
    expect(registry.getMetric('   ')).toBeNull();

    registry.recordHttpRequest({ method: 'POST', status: 201, durationMs: 20 });
    expect(registry.getMetric('http.server.requests', [{ key: 'status', value: '999' }])).toBeNull();

    const matched = registry.getMetric('http.server.requests', [{ key: 'status', value: '201' }]);
    expect(matched).not.toBeNull();
    expect(matched.measurements).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ statistic: 'COUNT', value: 1 })
      ])
    );

    expect(parseMetricTagFilters(['status:200', 'method:GET'])).toEqual([
      { key: 'status', value: '200' },
      { key: 'method', value: 'GET' }
    ]);
    expect(parseMetricTagFilters('status:404')).toEqual([{ key: 'status', value: '404' }]);
  });
});
