import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter } from 'react-router';
import App from './App';
import ErrorBoundary from './shared/components/ErrorBoundary';
import { AuthProvider } from './shared/context/AuthContext';
import { FlashProvider } from './shared/context/FlashContext';
import '@fontsource-variable/instrument-sans/wght.css';
import './index.css';

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <BrowserRouter>
      <AuthProvider>
        <FlashProvider>
          <ErrorBoundary>
            <App />
          </ErrorBoundary>
        </FlashProvider>
      </AuthProvider>
    </BrowserRouter>
  </StrictMode>,
);
