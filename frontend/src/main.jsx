import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter } from 'react-router';
import App from './App';
import ErrorBoundary from './shared/components/ErrorBoundary';
import { AuthProvider } from './shared/context/AuthContext';
import { ConfirmProvider } from './shared/context/ConfirmContext';
import { FlashProvider } from './shared/context/FlashContext';
import '@fontsource-variable/instrument-sans/wght.css';
import './index.css';

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <BrowserRouter>
      <AuthProvider>
        <FlashProvider>
          <ConfirmProvider>
            <ErrorBoundary>
              <App />
            </ErrorBoundary>
          </ConfirmProvider>
        </FlashProvider>
      </AuthProvider>
    </BrowserRouter>
  </StrictMode>,
);
