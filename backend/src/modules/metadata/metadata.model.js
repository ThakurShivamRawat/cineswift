import mongoose from 'mongoose';

function createMetadataSchema({
  idField,
  displayField,
  maxLength,
  normalizedField,
  statusField,
  extraFields = {},
  collection
}) {
  return new mongoose.Schema(
    {
      [idField]: {
        type: Number,
        required: true,
        unique: true
      },
      [displayField]: {
        type: String,
        required: true,
        trim: true,
        maxlength: maxLength
      },
      [normalizedField]: {
        type: String,
        required: true,
        unique: true
      },
      [statusField]: {
        type: String,
        enum: ['ACTIVE', 'INACTIVE'],
        required: true,
        default: 'ACTIVE'
      },
      ...extraFields
    },
    {
      timestamps: { createdAt: true, updatedAt: true },
      collection
    }
  );
}

const genreSchema = createMetadataSchema({
  idField: 'genreId',
  displayField: 'genreName',
  maxLength: 50,
  normalizedField: 'normalizedName',
  statusField: 'genreStatus',
  collection: 'genres'
});

const languageSchema = createMetadataSchema({
  idField: 'languageId',
  displayField: 'languageName',
  maxLength: 50,
  normalizedField: 'normalizedName',
  statusField: 'languageStatus',
  collection: 'languages'
});

const certificateSchema = createMetadataSchema({
  idField: 'certificateId',
  displayField: 'certificateSymbol',
  maxLength: 50,
  normalizedField: 'normalizedSymbol',
  statusField: 'certificateStatus',
  extraFields: {
    certificateDescription: {
      type: String,
      default: null,
      maxlength: 255
    }
  },
  collection: 'certificates'
});

const projectionSchema = createMetadataSchema({
  idField: 'projectionId',
  displayField: 'projectionName',
  maxLength: 100,
  normalizedField: 'normalizedName',
  statusField: 'projectionStatus',
  collection: 'projections'
});

export const Genre = mongoose.models.Genre || mongoose.model('Genre', genreSchema);
export const Language = mongoose.models.Language || mongoose.model('Language', languageSchema);
export const Certificate = mongoose.models.Certificate || mongoose.model('Certificate', certificateSchema);
export const Projection = mongoose.models.Projection || mongoose.model('Projection', projectionSchema);
