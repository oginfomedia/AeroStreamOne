import axios from 'axios';
import toast from 'react-hot-toast';
import { tokenStorage } from '../utils/tokenStorage';
import { API_URLS } from '../config/apiConfig';
import { attachAutoLogoutOn401 } from '../utils/authSession';

// Lets a caller mark a request as optional: its failure is handled by the caller and no toast is shown
// (e.g. the letterhead lookup on printable documents — the document still renders without it).
declare module 'axios' {
  interface AxiosRequestConfig {
    silentError?: boolean;
  }
}

const procurementApi = axios.create({
  baseURL: API_URLS.procurement,
  headers: { 'Content-Type': 'application/json' },
});

// ✅ Request interceptor – attach JWT token
procurementApi.interceptors.request.use(
  (config) => {
    const token = tokenStorage.getAccessToken();
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => Promise.reject(error)
);

procurementApi.interceptors.response.use(
  (res) => res,
  (err) => {
    const msg =
      err.response?.data?.message ||
      err.response?.data?.error ||
      'Procurement service unreachable.';
    if (!err.config?.silentError) toast.error(msg);
    return Promise.reject(err);
  }
);
attachAutoLogoutOn401(procurementApi);

export default procurementApi;
