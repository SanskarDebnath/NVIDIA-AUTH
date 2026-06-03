import { createTheme } from '@mui/material';

const theme = createTheme({
  palette: {
    mode: 'dark',
    primary: { 
      main: '#6366f1', // Indigo
      light: '#818cf8',
      dark: '#4f46e5',
    },
    secondary: { 
      main: '#14b8a6', // Teal
      light: '#2dd4bf',
      dark: '#0d9488',
    },
    background: { 
      default: '#090a0f', 
      paper: '#11131e' 
    },
    text: { 
      primary: '#f3f4f6', 
      secondary: '#9ca3af' 
    },
  },
  shape: { 
    borderRadius: 12 
  },
  typography: {
    fontFamily: 'Inter, ui-sans-serif, system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif',
    h6: { 
      fontWeight: 800,
      letterSpacing: '-0.02em',
    },
    subtitle2: {
      fontWeight: 700,
      letterSpacing: '0.02em',
    },
    button: { 
      textTransform: 'none', 
      fontWeight: 700,
    },
  },
  components: {
    MuiButton: {
      styleOverrides: {
        root: {
          borderRadius: 8,
          padding: '6px 16px',
        },
      },
    },
    MuiOutlinedInput: {
      styleOverrides: {
        root: {
          borderRadius: 8,
        },
      },
    },
  },
});

export default theme;

