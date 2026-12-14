import mongoose from 'mongoose';

export async function connectMongo(mongoUri) {
  if (mongoose.connection.readyState === 1) {
    return mongoose.connection;
  }
  mongoose.set('strictQuery', true);
  await mongoose.connect(mongoUri, {
    serverSelectionTimeoutMS: 5000
  });
  return mongoose.connection;
}

export async function disconnectMongo() {
  if (mongoose.connection.readyState !== 0) {
    await mongoose.disconnect();
  }
}

export async function getMongoHealth() {
  const start = Date.now();
  try {
    if (mongoose.connection.readyState !== 1 || !mongoose.connection.db) {
      return { status: 'DOWN', error: 'MongoDB is not connected' };
    }
    await mongoose.connection.db.admin().ping();
    return {
      status: 'UP',
      details: { latencyMs: Date.now() - start }
    };
  } catch (err) {
    return {
      status: 'DOWN',
      error: err.message
    };
  }
}
