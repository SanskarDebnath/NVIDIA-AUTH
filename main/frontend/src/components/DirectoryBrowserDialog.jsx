import React, { useEffect, useState } from 'react';
import {
  Box,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Divider,
  FormControl,
  IconButton,
  InputLabel,
  List,
  ListItemButton,
  ListItemIcon,
  ListItemText,
  MenuItem,
  OutlinedInput,
  Select,
  Stack,
  Tooltip,
  Typography,
} from '@mui/material';
import FolderIcon from '@mui/icons-material/Folder';
import FolderSpecialIcon from '@mui/icons-material/FolderSpecial';
import ArrowUpwardIcon from '@mui/icons-material/ArrowUpward';
import HomeIcon from '@mui/icons-material/Home';
import RefreshIcon from '@mui/icons-material/Refresh';
import CloseIcon from '@mui/icons-material/Close';
import DriveEtaIcon from '@mui/icons-material/DriveEta';
import { browseWorkspace } from '../api/agentApi.js';

export default function DirectoryBrowserDialog({ open, onClose, onSelect, initialPath }) {
  const [currentPath, setCurrentPath] = useState('');
  const [parentPath, setParentPath] = useState(null);
  const [folders, setFolders] = useState([]);
  const [roots, setRoots] = useState([]);
  const [inputValue, setInputValue] = useState('');
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (open) {
      loadDirectory(initialPath || '');
    }
  }, [open, initialPath]);

  async function loadDirectory(path) {
    setLoading(true);
    setError(null);
    try {
      const data = await browseWorkspace(path);
      if (data.error) {
        setError(data.error);
      }
      setCurrentPath(data.currentPath || '');
      setParentPath(data.parentPath || null);
      setFolders(data.folders || []);
      setRoots(data.roots || []);
      setInputValue(data.currentPath || '');
    } catch (err) {
      setError(err.message || 'Failed to load directory');
    } finally {
      setLoading(false);
    }
  }

  function handleSelectRoot(event) {
    loadDirectory(event.target.value);
  }

  function handleFolderClick(folderPath) {
    loadDirectory(folderPath);
  }

  function handleGoUp() {
    if (parentPath) {
      loadDirectory(parentPath);
    }
  }

  function handleConfirm() {
    const clean = inputValue.trim();
    if (clean) {
      onSelect(clean);
      onClose();
    }
  }

  // Generate breadcrumbs from the current path
  const pathParts = currentPath.split(/[\\/]/).filter(Boolean);
  const isWindows = currentPath.includes(':') || (roots.length > 0 && roots[0].includes(':'));

  function handleBreadcrumbClick(index) {
    let targetPath = '';
    if (isWindows) {
      // For Windows, first element is typically the drive (e.g. C:)
      const drive = currentPath.split(/[\\/]/)[0];
      targetPath = drive + '\\' + pathParts.slice(1, index + 1).join('\\');
    } else {
      targetPath = '/' + pathParts.slice(0, index + 1).join('/');
    }
    loadDirectory(targetPath);
  }

  return (
    <Dialog
      open={open}
      onClose={onClose}
      maxWidth="md"
      fullWidth
      PaperProps={{
        sx: {
          background: 'rgba(17, 19, 30, 0.9)',
          backdropFilter: 'blur(16px)',
          border: '1px solid rgba(255, 255, 255, 0.1)',
          boxShadow: '0 24px 64px rgba(0, 0, 0, 0.5)',
          borderRadius: 3,
        },
      }}
    >
      <DialogTitle sx={{ m: 0, p: 2, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <Stack direction="row" spacing={1} alignItems="center">
          <FolderSpecialIcon color="primary" />
          <Typography variant="h6" component="div" sx={{ color: 'text.primary', fontWeight: 700 }}>
            Browse Folder
          </Typography>
        </Stack>
        <IconButton onClick={onClose} size="small" sx={{ color: 'text.secondary' }}>
          <CloseIcon fontSize="small" />
        </IconButton>
      </DialogTitle>
      <Divider sx={{ borderColor: 'rgba(255,255,255,0.08)' }} />
      <DialogContent sx={{ p: 2.5, display: 'flex', flexDirection: 'column', gap: 2, minHeight: '380px' }}>
        {/* Navigation Bar */}
        <Stack direction="row" spacing={1} alignItems="center">
          {roots.length > 0 && (
            <FormControl size="small" sx={{ minWidth: 100 }}>
              <InputLabel id="root-select-label" sx={{ color: 'text.secondary', fontSize: 13 }}>Drive</InputLabel>
              <Select
                labelId="root-select-label"
                value={roots.find(r => currentPath.startsWith(r)) || roots[0] || ''}
                label="Drive"
                onChange={handleSelectRoot}
                sx={{
                  color: 'text.primary',
                  '.MuiOutlinedInput-notchedOutline': { borderColor: 'rgba(255,255,255,0.1)' },
                  '&:hover .MuiOutlinedInput-notchedOutline': { borderColor: 'rgba(255,255,255,0.2)' },
                  fontSize: 13,
                }}
              >
                {roots.map((root) => (
                  <MenuItem key={root} value={root}>
                    <Stack direction="row" spacing={1} alignItems="center">
                      <DriveEtaIcon fontSize="inherit" color="secondary" />
                      <span>{root}</span>
                    </Stack>
                  </MenuItem>
                ))}
              </Select>
            </FormControl>
          )}

          <Tooltip title="Go to parent directory">
            <span>
              <IconButton
                size="small"
                onClick={handleGoUp}
                disabled={!parentPath}
                sx={{
                  border: '1px solid rgba(255,255,255,0.08)',
                  color: 'primary.main',
                  '&.Mui-disabled': { color: 'rgba(255,255,255,0.2)' }
                }}
              >
                <ArrowUpwardIcon fontSize="small" />
              </IconButton>
            </span>
          </Tooltip>

          <Tooltip title="Refresh directory listing">
            <IconButton
              size="small"
              onClick={() => loadDirectory(currentPath)}
              sx={{ border: '1px solid rgba(255,255,255,0.08)', color: 'text.secondary' }}
            >
              <RefreshIcon fontSize="small" />
            </IconButton>
          </Tooltip>

          {/* Path Breadcrumbs */}
          <Box
            sx={{
              flex: 1,
              display: 'flex',
              alignItems: 'center',
              p: '6px 12px',
              bgcolor: 'rgba(255, 255, 255, 0.03)',
              borderRadius: 2,
              border: '1px solid rgba(255, 255, 255, 0.05)',
              overflowX: 'auto',
              whiteSpace: 'nowrap',
              '&::-webkit-scrollbar': { height: '3px' },
            }}
          >
            <IconButton size="small" onClick={() => loadDirectory('')} sx={{ p: 0.25, mr: 1, color: 'text.secondary' }}>
              <HomeIcon fontSize="small" />
            </IconButton>
            <Typography variant="caption" sx={{ color: 'text.secondary', mr: 0.5 }}>/</Typography>
            {pathParts.map((part, index) => (
              <React.Fragment key={index}>
                {index > 0 && <Typography variant="caption" sx={{ color: 'rgba(255,255,255,0.3)', mx: 0.5 }}>/</Typography>}
                <Button
                  size="small"
                  onClick={() => handleBreadcrumbClick(index)}
                  sx={{
                    color: 'text.primary',
                    textTransform: 'none',
                    minWidth: 'auto',
                    p: '2px 6px',
                    borderRadius: 1,
                    fontSize: 12,
                    fontWeight: index === pathParts.length - 1 ? 700 : 500,
                    bgcolor: index === pathParts.length - 1 ? 'rgba(99, 102, 241, 0.15)' : 'transparent',
                    '&:hover': { bgcolor: 'rgba(255,255,255,0.08)' }
                  }}
                >
                  {part}
                </Button>
              </React.Fragment>
            ))}
          </Box>
        </Stack>

        {error && (
          <Typography variant="body2" color="error" sx={{ px: 1, fontWeight: 500 }}>
            Error: {error}
          </Typography>
        )}

        {/* Directory List Container */}
        <Box
          sx={{
            flex: 1,
            maxHeight: '300px',
            overflow: 'auto',
            border: '1px solid rgba(255,255,255,0.08)',
            borderRadius: 2.5,
            bgcolor: 'rgba(0,0,0,0.2)',
            '&::-webkit-scrollbar': { width: '6px' },
            '&::-webkit-scrollbar-thumb': { bgcolor: 'rgba(255,255,255,0.12)', borderRadius: '4px' },
          }}
        >
          {loading ? (
            <Stack sx={{ p: 4 }} alignItems="center" justifyContent="center" spacing={1}>
              <Typography variant="body2" sx={{ color: 'text.secondary', animate: 'pulse 1.5s infinite' }}>
                Loading folders...
              </Typography>
            </Stack>
          ) : folders.length === 0 ? (
            <Typography variant="body2" sx={{ color: 'text.secondary', p: 3, textAlign: 'center', fontStyle: 'italic' }}>
              No directories found.
            </Typography>
          ) : (
            <List dense disablePadding>
              {folders.map((folder) => (
                <ListItemButton
                  key={folder.path}
                  onClick={() => handleFolderClick(folder.path)}
                  sx={{
                    py: 1,
                    px: 2,
                    borderBottom: '1px solid rgba(255,255,255,0.03)',
                    transition: 'all 0.15s ease',
                    '&:hover': {
                      bgcolor: 'rgba(99, 102, 241, 0.08)',
                      pl: 2.5,
                    },
                  }}
                >
                  <ListItemIcon sx={{ minWidth: 36, color: 'secondary.main' }}>
                    <FolderIcon fontSize="small" />
                  </ListItemIcon>
                  <ListItemText
                    primary={folder.name}
                    primaryTypographyProps={{
                      color: 'text.primary',
                      fontSize: 13,
                      fontWeight: 500,
                    }}
                  />
                </ListItemButton>
              ))}
            </List>
          )}
        </Box>

        {/* Selected Path Input Field */}
        <Box>
          <Typography variant="caption" sx={{ color: 'text.secondary', display: 'block', mb: 0.5, fontWeight: 600 }}>
            SELECTED FOLDER PATH:
          </Typography>
          <OutlinedInput
            size="small"
            fullWidth
            value={inputValue}
            onChange={(e) => setInputValue(e.target.value)}
            sx={{
              color: 'text.primary',
              bgcolor: 'rgba(0,0,0,0.1)',
              fontSize: 13,
              '.MuiOutlinedInput-notchedOutline': { borderColor: 'rgba(255,255,255,0.1)' },
              '&.Mui-focused .MuiOutlinedInput-notchedOutline': { borderColor: 'primary.main' },
            }}
          />
        </Box>
      </DialogContent>
      <Divider sx={{ borderColor: 'rgba(255,255,255,0.08)' }} />
      <DialogActions sx={{ p: 2, gap: 1 }}>
        <Button onClick={onClose} variant="text" sx={{ color: 'text.secondary', fontWeight: 600 }}>
          Cancel
        </Button>
        <Button onClick={handleConfirm} variant="contained" color="primary" sx={{ px: 3, fontWeight: 700 }}>
          Select Folder
        </Button>
      </DialogActions>
    </Dialog>
  );
}
