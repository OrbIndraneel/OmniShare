const DB_NAME = 'QRTransferDB';
const DB_VERSION = 1;

let dbPromise = null;

/**
 * Opens and initializes the IndexedDB database.
 * @returns {Promise<IDBDatabase>}
 */
export function openDB() {
  if (dbPromise) return dbPromise;

  dbPromise = new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);

    request.onupgradeneeded = (event) => {
      const db = event.target.result;

      if (!db.objectStoreNames.contains('transfers')) {
        const transferStore = db.createObjectStore('transfers', { keyPath: 'fileId' });
        transferStore.createIndex('createdAt', 'createdAt', { unique: false });
      }

      if (!db.objectStoreNames.contains('chunks')) {
        const chunkStore = db.createObjectStore('chunks', { keyPath: ['fileId', 'chunkIndex'] });
        chunkStore.createIndex('fileId', 'fileId', { unique: false });
      }
    };

    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });

  return dbPromise;
}

/**
 * Saves or updates metadata for a file transfer.
 */
export async function saveTransferMetadata(meta) {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction('transfers', 'readwrite');
    const store = tx.objectStore('transfers');
    
    const record = {
      fileId: meta.fileId,
      fileName: meta.fileName || `transfer_${meta.fileId}`,
      fileSize: meta.fileSize || 0,
      compressedSize: meta.compressedSize || 0,
      totalChunks: meta.totalChunks,
      fileHash: meta.fileHash || '',
      compression: meta.compression || 'none',
      chunkSize: meta.chunkSize || 1200,
      createdAt: meta.createdAt || Date.now(),
      completedAt: meta.completedAt || null
    };

    const req = store.put(record);
    req.onsuccess = () => resolve(record);
    req.onerror = () => reject(req.error);
  });
}

/**
 * Retrieves metadata for a specific transfer by fileId.
 */
export async function getTransferMetadata(fileId) {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction('transfers', 'readonly');
    const store = tx.objectStore('transfers');
    const req = store.get(fileId);
    req.onsuccess = () => resolve(req.result || null);
    req.onerror = () => reject(req.error);
  });
}

/**
 * Gets all saved file transfers (for resume panel).
 */
export async function getAllTransfers() {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction('transfers', 'readonly');
    const store = tx.objectStore('transfers');
    const index = store.index('createdAt');
    const req = index.getAll();
    req.onsuccess = () => resolve(req.result || []);
    req.onerror = () => reject(req.error);
  });
}

/**
 * Saves a chunk binary payload to IndexedDB.
 * Returns true if new chunk saved, false if duplicate skipped.
 */
export async function saveChunk(fileId, chunkIndex, chunkData) {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction('chunks', 'readwrite');
    const store = tx.objectStore('chunks');

    const key = [fileId, chunkIndex];
    const checkReq = store.get(key);

    checkReq.onsuccess = () => {
      if (checkReq.result) {
        // Duplicate chunk already exists
        resolve({ isDuplicate: true });
        return;
      }

      const putReq = store.put({
        fileId,
        chunkIndex,
        chunkData, // Raw Uint8Array stored directly
        savedAt: Date.now()
      });

      putReq.onsuccess = () => resolve({ isDuplicate: false });
      putReq.onerror = () => reject(putReq.error);
    };

    checkReq.onerror = () => reject(checkReq.error);
  });
}

/**
 * Retrieves a single chunk record by fileId and chunkIndex.
 */
export async function getChunk(fileId, chunkIndex) {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction('chunks', 'readonly');
    const store = tx.objectStore('chunks');
    const req = store.get([fileId, chunkIndex]);
    req.onsuccess = () => resolve(req.result || null);
    req.onerror = () => reject(req.error);
  });
}

/**
 * Gets count of unique chunks stored for a transfer.
 */
export async function getStoredChunkCount(fileId) {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction('chunks', 'readonly');
    const store = tx.objectStore('chunks');
    const index = store.index('fileId');
    const req = index.count(IDBKeyRange.only(fileId));
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

/**
 * Gets array of missing chunk indices for a transfer.
 */
export async function getMissingChunkIndices(fileId, totalChunks) {
  const db = await openDB();
  const storedIndices = new Set();

  await new Promise((resolve, reject) => {
    const tx = db.transaction('chunks', 'readonly');
    const store = tx.objectStore('chunks');
    const index = store.index('fileId');
    const req = index.openKeyCursor(IDBKeyRange.only(fileId));

    req.onsuccess = (event) => {
      const cursor = event.target.result;
      if (cursor) {
        // cursor.primaryKey is [fileId, chunkIndex]
        if (Array.isArray(cursor.primaryKey)) {
          storedIndices.add(cursor.primaryKey[1]);
        }
        cursor.continue();
      } else {
        resolve();
      }
    };
    req.onerror = () => reject(req.error);
  });

  const missing = [];
  for (let i = 0; i < totalChunks; i++) {
    if (!storedIndices.has(i)) {
      missing.push(i);
    }
  }

  return missing;
}

/**
 * Deletes all chunks and metadata associated with a fileId.
 */
export async function deleteTransfer(fileId) {
  const db = await openDB();
  const tx = db.transaction(['transfers', 'chunks'], 'readwrite');
  
  // Delete metadata
  tx.objectStore('transfers').delete(fileId);

  // Delete chunks via index range cursor
  const chunkStore = tx.objectStore('chunks');
  const index = chunkStore.index('fileId');
  const req = index.openKeyCursor(IDBKeyRange.only(fileId));

  req.onsuccess = (event) => {
    const cursor = event.target.result;
    if (cursor) {
      chunkStore.delete(cursor.primaryKey);
      cursor.continue();
    }
  };

  return new Promise((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}
