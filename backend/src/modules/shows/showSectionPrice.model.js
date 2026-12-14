import mongoose from 'mongoose';

const showSectionPriceSchema = new mongoose.Schema(
  {
    priceId: {
      type: Number,
      required: true,
      unique: true,
      index: true
    },
    showId: {
      type: Number,
      required: true,
      index: true
    },
    sectionId: {
      type: Number,
      required: true
    },
    price: {
      type: Number,
      required: true,
      min: 0.01
    }
  },
  {
    timestamps: true,
    collection: 'show_section_prices',
    versionKey: false
  }
);

showSectionPriceSchema.index({ showId: 1, sectionId: 1 }, { unique: true });

export const ShowSectionPrice =
  mongoose.models.ShowSectionPrice ||
  mongoose.model('ShowSectionPrice', showSectionPriceSchema);
