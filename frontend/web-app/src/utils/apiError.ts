// Turns any axios error into a plain string that is safe to show in a toast.
//
// The services answer errors in different shapes: inventory sends a plain string, others send
// { message } or { status, errors: [...] }, Spring's defaults send { error, path, ... }, and a
// blob download sends a Blob. Passing such an object straight to toast() renders nothing or
// crashes React ("Objects are not valid as a React child"), so always go through this helper.
export function apiErrorMessage(err: unknown, fallback = 'Something went wrong.'): string {
  const data = (err as any)?.response?.data;
  if (typeof data === 'string' && data.trim()) return data;
  if (data && typeof data === 'object' && !(data instanceof Blob)) {
    if (typeof data.message === 'string' && data.message.trim()) return data.message;
    if (Array.isArray(data.errors) && data.errors.length > 0) return data.errors.join('; ');
    if (typeof data.error === 'string' && data.error.trim()) return data.error;
  }
  const status = (err as any)?.response?.status;
  if (status === 403) return 'You do not have permission to do this.';
  if (status === 413) return 'File is too large.';
  return fallback;
}
