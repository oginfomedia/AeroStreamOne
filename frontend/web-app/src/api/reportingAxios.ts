import axios from 'axios';
import toast from 'react-hot-toast';
import { tokenStorage } from '../utils/tokenStorage';
import { API_URLS } from '../config/apiConfig';
import { attachAutoLogoutOn401 } from '../utils/authSession';

// reporting-service (port 8088) — reached through the api-gateway route /api/reports/**.
const reportingApi = axios.create({
  baseURL: API_URLS.reporting,
  headers: { 'Content-Type': 'application/json' },
});

reportingApi.interceptors.request.use(
  (config) => {
    const token = tokenStorage.getAccessToken();
    if (token) config.headers.Authorization = `Bearer ${token}`;
    return config;
  },
  (error) => Promise.reject(error)
);

reportingApi.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status !== 401) {
      toast.error(error.response?.data?.message || 'Reporting service error. Is reporting-service running?');
    }
    return Promise.reject(error);
  }
);
attachAutoLogoutOn401(reportingApi);

export default reportingApi;
