import React from 'react';
import Header from './components/Header.jsx';
import EncoderView from './components/Encoder/EncoderView.jsx';
import DecoderView from './components/Decoder/DecoderView.jsx';
import { TransferProvider, useTransfer } from './context/TransferContext.jsx';

function MainAppContent() {
  const { activeTab } = useTransfer();

  return (
    <div className="min-h-screen bg-slate-950 text-slate-100 flex flex-col selection:bg-sky-500 selection:text-white">
      <Header />

      <main className="flex-1 max-w-6xl w-full mx-auto px-4 py-8">
        {activeTab === 'encoder' ? <EncoderView /> : <DecoderView />}
      </main>

      <footer className="border-t border-slate-900 bg-slate-950 py-6 text-center text-xs text-slate-500 space-y-1">
        <p>QR-Indexed Offline File Transfer System • Production Build v2.0</p>
        <p className="font-mono text-[11px]">
          Binary Protocol Mode • 1,200B Chunks • CRC-32 & SHA-256 Verified • 100% Zero-Network Air Gap
        </p>
      </footer>
    </div>
  );
}

export default function App() {
  return (
    <TransferProvider>
      <MainAppContent />
    </TransferProvider>
  );
}
