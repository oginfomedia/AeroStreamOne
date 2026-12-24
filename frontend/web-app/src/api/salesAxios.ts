import axios from 'axios';
import toast from 'react-hot-toast';
import { tokenStorage } from '../utils/tokenStorage';
import { API_URLS } from '../config/apiConfig';
import { attachAutoLogoutOn401 } from '../utils/authSession';

const salesApi = axios.create({
  baseURL: API_URLS.sales,
  headers: { 'Content-Type': 'application/json' },
});

salesApi.interceptors.request.use(
  (config) => {
    const token = tokenStorage.getAccessToken();
    if (token) config.headers.Authorization = `Bearer ${token}`;
    return config;
  },
  (error) => Promise.reject(error)
);

salesApi.interceptors.response.use(
  (response) => response,
  (error) => {
    // sales-service errors are ApiResponse(code, text): message holds a code like "CONFLICT" and
    // data holds the readable reason — show the reason when there is one.
    const body = error.response?.data;
    const message =
      (typeof body?.data === 'string' && body.data.trim() ? body.data : null) ||
      body?.message ||
      'Sales service error. Check if sales-service is running on port 8091.';
    if (error.response?.status !== 401) toast.error(message);
    return Promise.reject(error);
  }
);
attachAutoLogoutOn401(salesApi);

export default salesApi;
