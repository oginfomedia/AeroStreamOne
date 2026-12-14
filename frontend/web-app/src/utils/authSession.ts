import { AxiosInstance } from 'axios';
import toast from 'react-hot-toast';
import { tokenStorage } from './tokenStorage';

let isHandlingExpiry = false;

// Reads the `exp` timestamp from the JWT token (middle part of header.payload.signature)
export const getTokenExpiryMs = (token: string | null): number | null => {
  if (!token) return null;
  try {
    const payloadBase64 = token.split('.')[1];
    if (!payloadBase64) return null;
    // JWT uses base64url (- and _), convert to standard base64 for atob()
    const base64 = payloadBase64.replace(/-/g, '+').replace(/_/g, '/');
    const payload = JSON.parse(atob(base64));
    return typeof payload.exp === 'number' ? payload.exp * 1000 : null;
  } catch {
    return null;
  }
};

export const isTokenExpired = (token: string | null): boolean => {
  const expMs = getTokenExpiryMs(token);
  if (!expMs) return true;
  return Date.now() >= expMs;
};

export const handleSessionExpired = () => {
  // Guard: if 5 API calls fail with 401 at the same time, redirect only once
  if (isHandlingExpiry) return;
  isHandlingExpiry = true;

  tokenStorage.clear();
  toast.error('Session expired. Please log in again.');

  const isSupplier =
    window.location.pathname === '/supplier' ||
    window.location.pathname.startsWith('/supplier/');
  window.location.href = isSupplier ? '/supplier/login' : '/login';
};

// Attach this to any Axios client so a 401 automatically logs the user out
export const attachAutoLogoutOn401 = (client: AxiosInstance) => {
  client.interceptors.response.use(
    (response) => response,
    (error) => {
      const url: string = error.config?.url || '';
      const isPublicAuthCall =
        url.includes('/login') ||
        url.includes('/register') ||
        url.includes('/refresh-token');

      if (error.response?.status === 401 && !isPublicAuthCall) {
        handleSessionExpired();
      }
      return Promise.reject(error);
    }
  );
};