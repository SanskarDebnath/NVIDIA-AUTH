import React from 'react';
import { IconButton, List, ListItemButton, ListItemText, Paper, Stack, TextField, Tooltip, Typography } from '@mui/material';
import RefreshIcon from '@mui/icons-material/Refresh';
import SearchIcon from '@mui/icons-material/Search';

export default function FileExplorer({ files, onRefresh, onOpen, busy }) {
  const [filter, setFilter] = React.useState('');
  const visibleFiles = files.filter((file) => file.toLowerCase().includes(filter.toLowerCase()));

  return (
    <Paper variant="outlined" className="panel file-panel">
      <Stack direction="row" justifyContent="space-between" alignItems="center">
        <Stack direction="row" alignItems="center" spacing={1}>
          <SearchIcon color="primary" fontSize="small" />
          <Typography variant="subtitle2">Files</Typography>
        </Stack>
        <Tooltip title="Refresh files">
          <IconButton size="small" onClick={onRefresh} disabled={busy}>
            <RefreshIcon fontSize="small" />
          </IconButton>
        </Tooltip>
      </Stack>
      <TextField
        size="small"
        fullWidth
        placeholder="Filter files"
        value={filter}
        onChange={(event) => setFilter(event.target.value)}
        disabled={busy}
      />
      <List dense className="file-list">
        {visibleFiles.map((file) => (
          <ListItemButton key={file} onClick={() => onOpen(file)} disabled={busy}>
            <ListItemText primary={file} primaryTypographyProps={{ noWrap: true, fontSize: 13 }} />
          </ListItemButton>
        ))}
      </List>
      <Typography variant="caption" color="text.secondary">
        {visibleFiles.length} of {files.length} files
      </Typography>
    </Paper>
  );
}
