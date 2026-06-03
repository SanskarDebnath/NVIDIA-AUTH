import React, { useState } from 'react';
import { Button, Paper, Stack, TextField, Typography } from '@mui/material';
import PlayArrowIcon from '@mui/icons-material/PlayArrow';
import TerminalIcon from '@mui/icons-material/Terminal';

export default function CommandPanel({ onRun, busy }) {
  const [command, setCommand] = useState('');

  function submit(start) {
    const clean = command.trim();
    if (!clean) return;
    onRun(clean, start);
  }

  return (
    <Paper variant="outlined" className="panel">
      <Typography variant="subtitle2">Command</Typography>
      <TextField
        size="small"
        fullWidth
        placeholder="npm run build"
        value={command}
        onChange={(event) => setCommand(event.target.value)}
        disabled={busy}
      />
      <Stack direction="row" spacing={1}>
        <Button startIcon={<TerminalIcon />} variant="outlined" onClick={() => submit(false)} disabled={busy}>
          Run
        </Button>
        <Button startIcon={<PlayArrowIcon />} variant="contained" onClick={() => submit(true)} disabled={busy}>
          Start
        </Button>
      </Stack>
    </Paper>
  );
}
