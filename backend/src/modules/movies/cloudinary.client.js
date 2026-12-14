import crypto from 'node:crypto';
import { BadGatewayError } from '../../common/errors/appError.js';

export function createDisabledCloudinaryClient() {
  return {
    isEnabled() {
      return false;
    },
    async uploadImage() {
      throw new Error('Cloudinary storage client is disabled');
    },
    async deleteImage() {
      // no-op when disabled
    }
  };
}

export function createFakeLocalCloudinaryClient({ cloudName = 'cineswift-local' } = {}) {
  let enabled = true;
  const uploaded = new Map();
  const deletedPublicIds = [];

  return {
    uploaded,
    deletedPublicIds,
    setEnabled(next) {
      enabled = Boolean(next);
    },
    reset() {
      uploaded.clear();
      deletedPublicIds.length = 0;
    },
    isEnabled() {
      return enabled;
    },
    async uploadImage(imageBytes, folder, publicId) {
      const cleanFolder = folder ? folder.replace(/^\/+|\/+$/g, '') : '';
      const resolvedPublicId =
        publicId ||
        (cleanFolder ? `${cleanFolder}/${crypto.randomUUID()}` : crypto.randomUUID());
      const assetId = `asset_${crypto.randomUUID().replace(/-/g, '').slice(0, 16)}`;
      const secureUrl = `https://res.cloudinary.com/${cloudName}/image/upload/${resolvedPublicId}`;
      const deliveryUrl = `https://res.cloudinary.com/${cloudName}/image/upload/f_auto,q_auto,w_600,c_limit/${resolvedPublicId}`;
      const bytes = Buffer.isBuffer(imageBytes) ? imageBytes.length : 0;

      uploaded.set(resolvedPublicId, { assetId, secureUrl, deliveryUrl, bytes });

      return {
        publicId: resolvedPublicId,
        assetId,
        secureUrl,
        deliveryUrl,
        format: null,
        width: 0,
        height: 0,
        bytes
      };
    },
    async deleteImage(publicId) {
      if (!publicId || !publicId.trim()) {
        return;
      }
      uploaded.delete(publicId);
      deletedPublicIds.push(publicId);
    }
  };
}

function buildCloudinarySignature(params, apiSecret) {
  const canonical = Object.keys(params)
    .filter((k) => params[k] !== undefined && params[k] !== null && params[k] !== '')
    .sort()
    .map((k) => `${k}=${params[k]}`)
    .join('&');
  return crypto.createHash('sha1').update(`${canonical}${apiSecret}`).digest('hex');
}

export function createRealCloudinaryClient({
  cloudName,
  apiKey,
  apiSecret,
  fetchFn = fetch
}) {
  const apiBase = `https://api.cloudinary.com/v1_1/${encodeURIComponent(cloudName)}/image`;

  return {
    isEnabled() {
      return true;
    },

    async uploadImage(imageBytes, folder, publicId) {
      try {
        const timestamp = Math.floor(Date.now() / 1000);
        const signParams = {
          overwrite: 'false',
          timestamp
        };
        if (folder && folder.trim()) {
          signParams.folder = folder.trim();
        }
        if (publicId && publicId.trim()) {
          signParams.public_id = publicId.trim();
        }
        const signature = buildCloudinarySignature(signParams, apiSecret);

        const form = new FormData();
        form.append('file', new Blob([imageBytes]), 'poster');
        form.append('api_key', apiKey);
        form.append('timestamp', String(timestamp));
        form.append('overwrite', 'false');
        form.append('signature', signature);
        if (signParams.folder) form.append('folder', signParams.folder);
        if (signParams.public_id) form.append('public_id', signParams.public_id);

        const response = await fetchFn(`${apiBase}/upload`, {
          method: 'POST',
          body: form
        });
        if (!response.ok) {
          throw new Error(`HTTP ${response.status}`);
        }
        const payload = await response.json();
        const returnedPublicId = payload.public_id;
        const secureUrl = payload.secure_url;
        const deliveryUrl = `https://res.cloudinary.com/${cloudName}/image/upload/f_auto,q_auto,w_600,c_limit/${returnedPublicId}`;

        return {
          publicId: returnedPublicId,
          assetId: payload.asset_id || null,
          secureUrl,
          deliveryUrl: deliveryUrl || secureUrl,
          format: payload.format || null,
          width: Number.isFinite(payload.width) ? payload.width : 0,
          height: Number.isFinite(payload.height) ? payload.height : 0,
          bytes: Number.isFinite(payload.bytes) ? payload.bytes : imageBytes.length
        };
      } catch (err) {
        throw new BadGatewayError(`Cloudinary upload failed: ${err.message}`);
      }
    },

    async deleteImage(publicId) {
      if (!publicId || !publicId.trim()) {
        return;
      }
      try {
        const timestamp = Math.floor(Date.now() / 1000);
        const signParams = {
          invalidate: 'true',
          public_id: publicId.trim(),
          timestamp
        };
        const signature = buildCloudinarySignature(signParams, apiSecret);

        const body = new URLSearchParams({
          public_id: publicId.trim(),
          api_key: apiKey,
          timestamp: String(timestamp),
          invalidate: 'true',
          signature
        });

        const response = await fetchFn(`${apiBase}/destroy`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
          body: body.toString()
        });
        if (!response.ok) {
          throw new Error(`HTTP ${response.status}`);
        }
      } catch (err) {
        throw new BadGatewayError(`Cloudinary deletion failed: ${err.message}`);
      }
    }
  };
}

export function createCloudinaryStorageClient(config = {}) {
  const adapter = config.cloudinaryAdapter || 'auto';
  if (adapter === 'fake') {
    return createFakeLocalCloudinaryClient({
      cloudName: config.cloudinaryCloudName || 'cineswift-local'
    });
  }
  if (adapter === 'disabled') {
    return createDisabledCloudinaryClient();
  }

  if (
    config.cloudinaryEnabled &&
    config.cloudinaryCloudName &&
    config.cloudinaryApiKey &&
    config.cloudinaryApiSecret
  ) {
    return createRealCloudinaryClient({
      cloudName: config.cloudinaryCloudName,
      apiKey: config.cloudinaryApiKey,
      apiSecret: config.cloudinaryApiSecret
    });
  }

  return createDisabledCloudinaryClient();
}
