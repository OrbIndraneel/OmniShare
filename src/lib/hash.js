/**
 * Calculates SHA-256 hash using the Web Crypto API.
 * 
 * @param {ArrayBuffer|Uint8Array} data 
 * @returns {Promise<string>} Hexadecimal SHA-256 hash string
 */
export async function calculateSHA256(data) {
  let buffer;
  if (data instanceof ArrayBuffer) {
    buffer = data;
  } else if (data instanceof Uint8Array) {
    buffer = data.buffer.slice(data.byteOffset, data.byteOffset + data.byteLength);
  } else {
    throw new Error('Invalid input to calculateSHA256');
  }

  // Use Web Crypto API
  const hashBuffer = await crypto.subtle.digest('SHA-256', buffer);
  const hashArray = Array.from(new Uint8Array(hashBuffer));
  return hashArray.map(b => b.toString(16).padStart(2, '0')).join('');
}
