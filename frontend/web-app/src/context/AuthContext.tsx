// src/context/AuthContext.tsx
import React, { createContext, useContext, useState, useEffect, ReactNode } from 'react';
import { loginUser, registerUser, logoutUser } from '../api/authAxios';
import { tokenStorage } from '../utils/tokenStorage';
import toast from 'react-hot-toast';
import { getTokenExpiryMs, handleSessionExpired, isTokenExpired } from '../utils/authSession';

interface User {
  id?: number;
  username: string;
  email: string;
  roles: string[];
  fullName?: string | null;
  citizenshipCountry?: string | null;
  securityClearance?: string | null;
  itarAuthorized?: boolean;
}

interface AuthContextType {
  user: User | null;
  token: string | null;
  isLoading: boolean;
  login: (username: string, password: string) => Promise<boolean>;
  register: (userData: {
    username: string;
    email: string;
    password: string;
  }) => Promise<boolean>;
  logout: () => Promise<void>;
  isAuthenticated: boolean;
  hasRole: (role: string) => boolean;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};

interface AuthProviderProps {
  children: ReactNode;
}

export const AuthProvider: React.FC<AuthProviderProps> = ({ children }) => {
  const [user, setUser] = useState<User | null>(null);
  const [token, setToken] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(true);

  // Load stored token on mount — ignore if already expired
useEffect(() => {
  const storedToken = tokenStorage.getAccessToken();
  const storedUser = tokenStorage.getUser();
  if (storedToken && storedUser && !isTokenExpired(storedToken)) {
    setToken(storedToken);
    setUser(storedUser);
  } else if (storedToken || storedUser) {
    tokenStorage.clear();
  }
  setIsLoading(false);
}, []);

// Auto-logout the exact moment the active JWT expires (even if user is idle)
useEffect(() => {
  if (!token) return;
  const expMs = getTokenExpiryMs(token);
  if (!expMs) return;

  const msUntilExpiry = expMs - Date.now();
  if (msUntilExpiry <= 0) {
    handleSessionExpired();
    return;
  }

  const timer = window.setTimeout(() => {
    handleSessionExpired();
  }, msUntilExpiry);

  return () => window.clearTimeout(timer);
}, [token]);

  const login = async (username: string, password: string): Promise<boolean> => {
    try {
      const response = await loginUser({ username, password });
      const {
        token, username: uname, email, roles, fullName,
        citizenshipCountry, securityClearance, itarAuthorized,
      } = response;
      const userObj = {
        username: uname, email, roles, fullName,
        citizenshipCountry, securityClearance, itarAuthorized,
      };
      setToken(token);
      setUser(userObj);
      toast.success(`Welcome back, ${uname}!`);
      return true;
    } catch (error: any) {
      const msg = error.response?.data?.message || 'Login failed';
      toast.error(msg);
      return false;
    }
  };

  const register = async (userData: {
    username: string;
    email: string;
    password: string;
  }): Promise<boolean> => {
    try {
      await registerUser(userData);
      toast.success('Registration successful! Please log in.');
      return true;
    } catch (error: any) {
      const msg = error.response?.data?.message || 'Registration failed';
      toast.error(msg);
      return false;
    }
  };

  const logout = async () => {
    try {
      const refreshToken = tokenStorage.getRefreshToken();
      if (refreshToken) {
        await logoutUser(refreshToken);
      }
    } catch (error) {
      console.error('Logout error:', error);
    } finally {
      // Always clear local state and tokens
      tokenStorage.clear();
      setToken(null);
      setUser(null);
      toast.success('Logged out');
    }
  };

  const hasRole = (role: string): boolean => {
    return user?.roles?.includes(role) || false;
  };

  const isAuthenticated = !!token && !!user;

  return (
    <AuthContext.Provider
      value={{
        user,
        token,
        isLoading,
        login,
        register,
        logout,
        isAuthenticated,
        hasRole,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
};