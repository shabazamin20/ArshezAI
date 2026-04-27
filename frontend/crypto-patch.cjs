// Polyfill crypto.getRandomValues for Node 16 (needed by Vite 5)
const crypto = require('crypto')
if (!crypto.getRandomValues) {
  crypto.getRandomValues = (arr) => crypto.webcrypto.getRandomValues(arr)
}
