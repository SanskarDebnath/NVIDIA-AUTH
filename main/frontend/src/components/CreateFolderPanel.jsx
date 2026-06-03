import React, { useState } from 'react';
import { IconButton, OutlinedInput, Paper, Stack, Tooltip, Typography } from '@mui/material';
import AddIcon from '@mui/icons-material/Add';

export default function CreateFolderPanel({ onCreate, busy }) {
  const [folderName, setFolderName] = useState('');

  function submit() {
    const clean = folderName.trim();
    if (!clean) return;
    onCreate(clean);
    setFolderName('');
  }

  return (
    <Paper variant="outlined" className="panel">
      <Typography variant="subtitle2">Create Folder</Typography>
      <Stack direction="row" spacing={1}>
        <OutlinedInput
          size="small"
          fullWidth
          placeholder="src/components"
          value={folderName}
          onChange={(event) => setFolderName(event.target.value)}
          onKeyDown={(event) => event.key === 'Enter' && submit()}
          disabled={busy}
        />
        <Tooltip title="Create folder">
          <span>
            <IconButton color="primary" onClick={submit} disabled={busy}>
              <AddIcon />
            </IconButton>
          </span>
        </Tooltip>
      </Stack>
    </Paper>
  );
}
