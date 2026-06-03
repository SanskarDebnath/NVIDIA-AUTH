import React, { useState } from 'react';
import { Button, Chip, IconButton, OutlinedInput, Paper, Stack, Tooltip, Typography } from '@mui/material';
import FolderOpenIcon from '@mui/icons-material/FolderOpen';
import RestartAltIcon from '@mui/icons-material/RestartAlt';
import DirectoryBrowserDialog from './DirectoryBrowserDialog.jsx';

export default function WorkspacePanel({ workspace, onSelect, onBrowse, onReset, busy }) {
  const [path, setPath] = useState(workspace?.path || '');
  const [dialogOpen, setDialogOpen] = useState(false);

  function submit() {
    const clean = path.trim();
    if (!clean) return;
    onSelect(clean);
  }

  return (
    <Paper variant="outlined" className="panel workspace-panel">
      <Stack direction="row" alignItems="center" justifyContent="space-between" spacing={1}>
        <Stack direction="row" alignItems="center" spacing={1}>
          <FolderOpenIcon color="primary" fontSize="small" />
          <Typography variant="subtitle2">Workspace</Typography>
        </Stack>
        <Tooltip title="Use default project folder">
          <IconButton size="small" onClick={onReset} disabled={busy}>
            <RestartAltIcon fontSize="small" />
          </IconButton>
        </Tooltip>
      </Stack>
      <Typography className="workspace-path" title={workspace?.path || ''}>
        {workspace?.path || 'No folder selected'}
      </Typography>
      <Stack direction="row" spacing={1} alignItems="center">
        <OutlinedInput
          size="small"
          fullWidth
          value={path}
          placeholder="C:\\Users\\Sanskar\\Desktop\\Project\\test"
          onChange={(event) => setPath(event.target.value)}
          onKeyDown={(event) => event.key === 'Enter' && submit()}
          disabled={busy}
        />
        <Button variant="contained" onClick={submit} disabled={busy}>
          Select
        </Button>
      </Stack>
      <Button variant="outlined" startIcon={<FolderOpenIcon />} onClick={() => setDialogOpen(true)} disabled={busy}>
        Browse local folder
      </Button>
      
      <DirectoryBrowserDialog
        open={dialogOpen}
        onClose={() => setDialogOpen(false)}
        onSelect={onSelect}
        initialPath={workspace?.path}
      />

      <Chip size="small" color="primary" variant="outlined" label="Agent reads and writes only inside this folder" />
    </Paper>
  );
}

