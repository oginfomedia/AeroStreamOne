// Central place for every backend service's base URL.
// By default, relative URLs (/api/...) are used so the frontend works identically
// on localhost, VPS IP, or any custom domain through the reverse proxy (api-gateway).
// Can still be overridden by REACT_APP_* environment variables if needed.
export const API_URLS = {
  auth: process.env.REACT_APP_AUTH_API_URL || '/api/auth',
  inventory: process.env.REACT_APP_INVENTORY_API_URL || '/api/v1',
  finance: process.env.REACT_APP_FINANCE_API_URL || '/api/v1',
  sales: process.env.REACT_APP_SALES_API_URL || '/api/v1',
  qa: process.env.REACT_APP_QA_API_URL || '/api/v1',
  production: process.env.REACT_APP_PRODUCTION_API_URL || '/api/v1',
  notification: process.env.REACT_APP_NOTIFICATION_API_URL || '/api/v1',
  productionResource: process.env.REACT_APP_PRODUCTION_RESOURCE_API_URL || '/api/v1',
  procurement: process.env.REACT_APP_PROCUREMENT_API_URL || '/api',
  workOrder: process.env.REACT_APP_WORK_ORDER_API_URL || '/api/v1',
  reporting: process.env.REACT_APP_REPORTING_API_URL || '/api/reports',
};

// Notification websocket — goes through api-gateway's dedicated `/ws/**` route
export const NOTIFICATION_WS_URL =
  process.env.REACT_APP_NOTIFICATION_WS_URL || '/ws';
