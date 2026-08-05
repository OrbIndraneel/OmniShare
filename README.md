# OmniShare 📡

<div align="center">

![React](https://img.shields.io/badge/React-18-blue?logo=react)
![Vite](https://img.shields.io/badge/Vite-6-purple?logo=vite)
![PWA](https://img.shields.io/badge/PWA-Enabled-success)
![Offline](https://img.shields.io/badge/100%25-Offline-brightgreen)
![License](https://img.shields.io/badge/License-MIT-orange)

**Secure, Offline QR-Based File Transfer System**

Transfer files between devices using only QR codes — **no Wi-Fi, Bluetooth, NFC, USB, or Internet required.**

</div>

---

## 📖 Overview

OmniShare is a Progressive Web Application (PWA) that enables completely offline file sharing through optical communication.

Instead of relying on any network connection, the application converts files into a sequence of QR codes. Another device scans those QR codes, reconstructs the original file, verifies its integrity, and downloads it locally.

The entire process is **air-gapped**, making it suitable for secure environments where traditional communication channels are unavailable or prohibited.

---

## ✨ Features

- 📷 QR-based file transfer
- 🔒 100% Offline (Air-Gapped)
- 📦 Automatic Compression
- ⚡ Binary QR Protocol
- 🧩 Chunked File Transfer
- ✔ CRC-32 verification for every chunk
- 🔐 SHA-256 integrity verification
- 💾 Resume interrupted transfers
- 📱 Progressive Web App (Installable)
- 🌙 Dark / Light Theme
- 📊 Live transfer statistics
- ⏱ ETA estimation
- 📂 IndexedDB persistent storage
- 🎥 Camera-based QR Scanner

---

## 🏗 Architecture

```text
             Sender Device
 ┌─────────────────────────────────┐
 │ Select File                     │
 │      │                          │
 │ Compression (Optional)          │
 │      │                          │
 │ Chunk File                      │
 │      │                          │
 │ Binary Encoding                 │
 │      │                          │
 │ Generate QR Sequence            │
 └──────────────┬──────────────────┘
                │
          Optical Transfer
         (Camera + QR Codes)
                │
 ┌──────────────▼──────────────────┐
 │ Receiver Device                 │
 │ Scan QR Codes                   │
 │ Verify CRC                      │
 │ Store Chunks                    │
 │ Reconstruct File                │
 │ Verify SHA-256                  │
 │ Download Original File          │
 └─────────────────────────────────┘
```

---

# 🚀 Tech Stack

| Category | Technologies |
|----------|--------------|
| Frontend | React 18 |
| Build Tool | Vite |
| Styling | Tailwind CSS |
| QR Generation | qrcode, qrcode-generator |
| QR Decoding | jsQR |
| Compression | Pako |
| Storage | IndexedDB |
| Hashing | SHA-256 |
| Error Detection | CRC-32 |
| Icons | Lucide React |
| PWA | vite-plugin-pwa |

---

# 📂 Project Structure

```
src/
│
├── components/
│   ├── Encoder/
│   ├── Decoder/
│   └── Header
│
├── context/
│   └── TransferContext
│
├── lib/
│   ├── binaryProtocol
│   ├── chunker
│   ├── compression
│   ├── crc32
│   ├── estimator
│   ├── hash
│   ├── reconstruction
│   └── storage
│
├── workers/
│   └── qrGenerator.worker
│
└── tests/
```

---

# ⚙ Installation

Clone the repository

```bash
git clone https://github.com/OrbIndraneel/OmniShare.git
```

Move into the project

```bash
cd OmniShare
```

Install dependencies

```bash
npm install
```

Start development server

```bash
npm run dev
```

Build for production

```bash
npm run build
```

Preview production build

```bash
npm run preview
```

---

# 📱 Usage

### Sender

1. Open OmniShare
2. Select **Send**
3. Upload a file
4. Enable compression (optional)
5. Generate QR sequence
6. Display QR codes

---

### Receiver

1. Open OmniShare
2. Select **Receive**
3. Allow camera access
4. Scan metadata QR
5. Scan all QR chunks
6. Download reconstructed file

---

# 🔒 Security

Every transfer is protected using:

- CRC-32 validation for every QR chunk
- SHA-256 verification after reconstruction
- Binary transfer protocol
- Offline optical transmission
- No cloud storage
- No external servers
- No Internet dependency

---

# 🌍 Progressive Web App

OmniShare can be installed like a native application.

Features include:

- Offline support
- Installable
- Fast loading
- Local storage
- Background caching

---

# 🧪 Testing

Run all tests

```bash
npm test
```

---

# 📈 Future Improvements

- [ ] Multi-file transfer
- [ ] Folder transfer
- [ ] Adaptive QR sizing
- [ ] Higher transfer speed
- [ ] Encryption before encoding
- [ ] Reed-Solomon error correction
- [ ] Mobile optimized scanning
- [ ] Cross-platform desktop application

---

# 🤝 Contributing

Contributions are welcome!

1. Fork the repository

2. Create your feature branch

```bash
git checkout -b feature/amazing-feature
```

3. Commit changes

```bash
git commit -m "Add amazing feature"
```

4. Push

```bash
git push origin feature/amazing-feature
```

5. Open a Pull Request

---

# 👨‍💻 Author

**Indraneel Mandal**

- GitHub: https://github.com/OrbIndraneel

---

# ⭐ Support

If you found this project useful, consider giving it a ⭐ on GitHub.

It helps others discover the project and supports future development.

---

<div align="center">

**Built with ❤️ using React, Vite and QR Technology**

</div>
