import 'fake-indexeddb/auto';

// Ensure crypto.subtle is available in tests
if (!globalThis.crypto || !globalThis.crypto.subtle) {
  const { webcrypto } = await import('node:crypto');
  globalThis.crypto = webcrypto;
}
