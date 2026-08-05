import React, { createContext, useContext, useState, useEffect } from 'react';
import { getAllTransfers } from '../lib/storage.js';

const TransferContext = createContext(null);

export function TransferProvider({ children }) {
  const [activeTab, setActiveTab] = useState('encoder'); // 'encoder' | 'decoder'
  const [theme, setTheme] = useState('dark');
  const [savedTransfers, setSavedTransfers] = useState([]);

  const refreshSavedTransfers = async () => {
    try {
      const transfers = await getAllTransfers();
      setSavedTransfers(transfers);
    } catch (err) {
      console.error('Failed to load saved transfers:', err);
    }
  };

  useEffect(() => {
    refreshSavedTransfers();
  }, []);

  const toggleTheme = () => {
    setTheme(prev => (prev === 'dark' ? 'light' : 'dark'));
  };

  useEffect(() => {
    if (theme === 'dark') {
      document.documentElement.classList.add('dark');
    } else {
      document.documentElement.classList.remove('dark');
    }
  }, [theme]);

  return (
    <TransferContext.Provider
      value={{
        activeTab,
        setActiveTab,
        theme,
        toggleTheme,
        savedTransfers,
        refreshSavedTransfers
      }}
    >
      {children}
    </TransferContext.Provider>
  );
}

export function useTransfer() {
  const context = useContext(TransferContext);
  if (!context) {
    throw new Error('useTransfer must be used within a TransferProvider');
  }
  return context;
}
