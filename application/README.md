# CineSwift Backend Application

CineSwift is a modern cinema reservation and ticketing backend application built with Spring Boot, PostgreSQL, and Redis.

---

## Cloudinary Movie Poster Storage Integration

CineSwift includes a robust, transaction-safe Cloudinary image storage integration for managing movie posters directly through administrative REST APIs while maintaining 100% backward compatibility with externally hosted poster URLs.

### 1. Configuration & Environment Variables

Cloudinary poster storage is completely optional and disabled by default. When disabled, CineSwift starts cleanly without credentials and permits managing external poster URLs.

#### Environment Variables (`.env` / System Environment)
```properties
# Enable Cloudinary Poster Storage (default: false)
CINESWIFT_POSTER_CLOUDINARY_ENABLED=true

# Cloudinary Account Credentials
CINESWIFT_POSTER_CLOUDINARY_CLOUD_NAME=your-cloud-name
CINESWIFT_POSTER_CLOUDINARY_API_KEY=your-api-key
CINESWIFT_POSTER_CLOUDINARY_API_SECRET=your-api-secret

# Whitelist of approved external poster hosts (comma-separated, optional)
CINESWIFT_POSTER_ALLOWED_HOSTS=images.cineswift.com,cdn.external.com
```

#### Application Properties (`application.properties`)
```properties
cineswift.poster.cloudinary.enabled=${CINESWIFT_POSTER_CLOUDINARY_ENABLED:false}
cineswift.poster.cloudinary.cloud-name=${CINESWIFT_POSTER_CLOUDINARY_CLOUD_NAME:}
cineswift.poster.cloudinary.api-key=${CINESWIFT_POSTER_CLOUDINARY_API_KEY:}
cineswift.poster.cloudinary.api-secret=${CINESWIFT_POSTER_CLOUDINARY_API_SECRET:}

# Multipart File Upload Limits
spring.servlet.multipart.max-file-size=5MB
spring.servlet.multipart.max-request-size=10MB
```

### 2. Supported Formats & Bounded Image Validation

All uploaded poster images are strictly validated prior to upload:
- **Allowed Formats**: JPEG (`.jpg`, `.jpeg`) and PNG (`.png`).
- **Rejected Formats**: SVG, GIF, WebP, TIFF, and all non-image files are rejected with `400 Bad Request`.
- **Magic Byte Verification**: Verifies genuine file signature headers regardless of file extension or declared MIME type.
- **Size Bounds**: Maximum file size is 5 MB.
- **Dimension Bounds**: Maximum resolution is 10,000 x 10,000 pixels.
- **Bounded Decoding**: Decodes raster previews using ceiling-division subsampling (`sample = max(1, (maxDim + 255) / 256)`) to catch corrupt or truncated files while bounding raster memory usage to `<= 512px`.

### 3. Architecture & Strict Transaction Separation

Cloudinary HTTP operations and PostgreSQL transactions are strictly separated:
- **Non-Transactional Orchestration**: `MoviePosterServiceImpl` performs validation and uploads assets to Cloudinary *outside* of any database transaction.
- **Isolated Persistence Boundary**: `MoviePosterPersistenceService` persists records in an isolated `@Transactional(propagation = Propagation.REQUIRES_NEW)` boundary with `PESSIMISTIC_WRITE` row-level locking.
- **Compensating Rollback**: If database persistence fails or times out, CineSwift automatically compensates by deleting the newly uploaded Cloudinary asset.
- **Post-Commit Cleanup**: Superseded or deleted Cloudinary assets are destroyed only after database transactions have successfully committed (`afterCommit` hooks).

### 4. Admin Poster Management APIs

All poster upload, replace, delete, and admin listing endpoints require `ROLE_ADMIN`:

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/movies/{movieId}/posters` | Upload new poster (`multipart/form-data`, param `file`) -> returns `201 Created` with `AdminMoviePosterResponse` |
| `PUT` | `/api/movies/{movieId}/posters/{posterId}` | Replace existing poster (`multipart/form-data`, param `file`) -> returns `200 OK` with updated metadata |
| `DELETE` | `/api/movies/{movieId}/posters/{posterId}` | Delete poster -> returns `204 No Content` and destroys Cloudinary asset |
| `GET` | `/api/movies/{movieId}/posters` | List all posters with metadata -> returns `200 OK` `List<AdminMoviePosterResponse>` |

#### Response DTO (`AdminMoviePosterResponse`)
```json
{
  "posterId": 1,
  "posterUrl": "https://res.cloudinary.com/.../f_auto,q_auto,w_600,c_limit/movies/1/posters/uuid",
  "format": "JPEG",
  "width": 600,
  "height": 900,
  "bytes": 45200,
  "storageProvider": "CLOUDINARY",
  "createdAt": "2026-11-14T10:00:00Z"
}
```

### 5. Disabled Mode Guard Matrix (HTTP 503)

When Cloudinary is disabled:
- **Upload / Replace**: Returns `503 Service Unavailable`.
- **Delete Cloudinary Poster**: Returns `503 Service Unavailable` *before* modifying the database.
- **Delete External Poster**: Allowed (`204 No Content`).
- **Movie Deletion with Cloudinary Posters**: Returns `503 Service Unavailable` *before* deleting the movie.
- **Movie Deletion with External Posters Only**: Allowed (`204 No Content`).
- **Legacy Update Removing Cloudinary Posters**: Returns `503 Service Unavailable` *before* modifying the database.
- **Legacy Update with External Posters Only**: Allowed (`200 OK`).
- **Poster Listing & Public Movie Reads**: Continue working normally (`200 OK`).

### 6. Backward Compatibility

Public Movie APIs (`GET /api/movies`, `GET /api/movies/{id}`) and `MovieResponse` preserve `Set<String> posterUrls` sorted in stable `posterId ASC` order, hiding internal Cloudinary asset IDs and keys. Legacy `CreateMovieRequest` and `UpdateMovieRequest` containing `posterUrls` continue to function seamlessly.
