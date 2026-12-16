import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { App } from './App.tsx';
import './styles.css';
import { w } from './words.ts';

document.documentElement.lang = w.lang;

// Back to the page that sent you to sign in (e.g. an MCP client's Connect page).
const after = sessionStorage.getItem('after-signin');
if (after && location.pathname === '/app/' && !location.search) {
  sessionStorage.removeItem('after-signin');
  history.replaceState(null, '', after);
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
