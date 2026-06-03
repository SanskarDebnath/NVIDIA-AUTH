import React, { useState } from 'react';
import { Button, Paper, TextField, Typography } from '@mui/material';
import BugReportIcon from '@mui/icons-material/BugReport';

export default function DebugPanel({ onDebug, busy }) {
  const [errorText, setErrorText] = useState('');

  function submit() {
    const clean = errorText.trim();
    if (!clean) return;
    onDebug(clean);
  }

  return (
    <Paper variant="outlined" className="panel">
      <Typography variant="subtitle2">Debug Error</Typography>
      <TextField
        multiline
        minRows={5}
        fullWidth
        placeholder="Paste the error here"
        value={errorText}
        onChange={(event) => setErrorText(event.target.value)}
        disabled={busy}
      />
      <Button startIcon={<BugReportIcon />} variant="contained" color="secondary" onClick={submit} disabled={busy}>
        Debug and Fix
      </Button>
    </Paper>
  );
}
