import React from 'react';
import {
  AppBar,
  Box,
  Chip,
  FormControl,
  InputLabel,
  MenuItem,
  Select,
  Stack,
  Toolbar,
  Typography,
} from '@mui/material';
import TuneIcon from '@mui/icons-material/Tune';

export default function HeaderBar({ providerLabel }) {
  return (
    <AppBar position="static" color="inherit" elevation={0} className="topbar">
      <Toolbar className="toolbar">
        <Stack direction="row" alignItems="center" spacing={1.5}>
          <Box className="brand-mark">
            <TuneIcon fontSize="small" />
          </Box>
          <Box className="brand-copy">
            <Typography variant="h6">Yukti Playbox</Typography>
            <Typography variant="body2" color="text.secondary">
              {providerLabel}
            </Typography>
          </Box>
        </Stack>
        <Stack direction="row" alignItems="center" spacing={1.5}>
          <Chip size="small" variant="outlined" label="Outputs" />
        </Stack>
      </Toolbar>
    </AppBar>
  );
}
