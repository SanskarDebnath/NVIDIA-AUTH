import React, { useEffect, useMemo, useState } from 'react';
import {
  Box,
  Button,
  CssBaseline,
  FormControl,
  InputLabel,
  MenuItem,
  Paper,
  Select,
  Stack,
  ThemeProvider,
  Typography,
} from '@mui/material';
import FolderIcon from '@mui/icons-material/Folder';
import SettingsIcon from '@mui/icons-material/Settings';
import AddIcon from '@mui/icons-material/Add';
import SearchIcon from '@mui/icons-material/Search';
import ExtensionIcon from '@mui/icons-material/Extension';
import BoltIcon from '@mui/icons-material/Bolt';
import SmartphoneIcon from '@mui/icons-material/Smartphone';
import HeaderBar from './components/HeaderBar.jsx';
import WorkspacePanel from './components/WorkspacePanel.jsx';
import FileExplorer from './components/FileExplorer.jsx';
import ChatPanel from './components/ChatPanel.jsx';
import CommandPanel from './components/CommandPanel.jsx';
import CreateFolderPanel from './components/CreateFolderPanel.jsx';
import ToolActivity from './components/ToolActivity.jsx';
import theme from './theme.js';
import {
  createFolder,
  chooseWorkspace,
  getFiles,
  getProviders,
  getWorkspace,
  openFile,
  resetWorkspace,
  runCommand,
  sendChat,
  setWorkspace,
} from './api/agentApi.js';

export default function App() {
  const [providers, setProviders] = useState([]);
  const [provider, setProvider] = useState('orchestrator');
  const [files, setFiles] = useState([]);
  const [workspace, setWorkspaceState] = useState(null);
  const [messages, setMessages] = useState([]);
  const [events, setEvents] = useState([]);
  const [sessionId, setSessionId] = useState(null);
  const [busy, setBusy] = useState(false);
  const [sidebarTab, setSidebarTab] = useState('explorer');

  const providerLabel = useMemo(
    () => providers.find((item) => item.id === provider)?.label || 'Autonomous Multi-Agent',
    [provider, providers],
  );

  async function refreshFiles() {
    const data = await getFiles('*');
    setFiles(data.files || []);
  }

  useEffect(() => {
    getProviders().then((data) => setProviders(data.providers || [])).catch(() => setProviders([]));
    getWorkspace().then(setWorkspaceState).catch(() => setWorkspaceState(null));
    refreshFiles().catch(() => setFiles([]));
  }, []);

  async function handleWorkspace(path) {
    const data = await setWorkspace(path);
    setWorkspaceState(data);
    setSessionId(null);
    setEvents([{ tool: 'workspace', input: path, output: `Selected workspace: ${data.path}` }]);
    await refreshFiles();
  }

  async function handleWorkspaceReset() {
    const data = await resetWorkspace();
    setWorkspaceState(data);
    setSessionId(null);
    setEvents([{ tool: 'workspace', input: 'default', output: `Selected workspace: ${data.path}` }]);
    await refreshFiles();
  }

  async function handleWorkspaceBrowse() {
    const data = await chooseWorkspace();
    setWorkspaceState(data);
    setSessionId(null);
    setEvents([{ tool: 'workspace', input: 'browse', output: `Selected workspace: ${data.path}` }]);
    await refreshFiles();
  }

  async function handleSend(text, attachments = []) {
    const clean = text.trim();
    if ((!clean && attachments.length === 0) || busy) return;

    setBusy(true);
    setMessages((current) => [...current, { role: 'user', text: clean || 'Analyze the attached screenshot.', attachments }]);
    setEvents([]);

    try {
      const response = await fetch('http://127.0.0.1:8080/api/chat', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ message: clean || 'Analyze the attached screenshot.', provider, sessionId, attachments }),
      });

      if (!response.ok) {
        throw new Error(await response.text());
      }

      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let buffer = '';

      while (true) {
        const { value, done } = await reader.read();
        if (done) break;

        buffer += decoder.decode(value, { stream: true });
        const lines = buffer.split('\n');
        buffer = lines.pop(); // Keep partial line

        for (const line of lines) {
          const trimmed = line.trim();
          if (trimmed.startsWith('data:')) {
            const dataStr = trimmed.slice(5).trim();
            if (!dataStr) continue;
            try {
              const event = JSON.parse(dataStr);
              if (event.type === 'text') {
                setMessages((current) => {
                  const last = current[current.length - 1];
                  if (last && last.role === 'assistant' && !last.isTool) {
                    return [...current.slice(0, -1), { ...last, text: last.text + '\n\n' + event.content }];
                  } else {
                    return [...current, { role: 'assistant', text: event.content }];
                  }
                });
              } else if (event.type === 'tool') {
                setMessages((current) => [
                  ...current,
                  {
                    role: 'assistant',
                    isTool: true,
                    tool: event.tool,
                    input: event.input,
                    output: event.output,
                  },
                ]);
                setEvents((current) => [...current, { tool: event.tool, input: event.input, output: event.output }]);
              } else if (event.type === 'done') {
                setSessionId(event.sessionId);
              } else if (event.type === 'error') {
                setMessages((current) => [...current, { role: 'assistant', text: `Error: ${event.content}` }]);
              }
            } catch (err) {
              console.error('Failed to parse SSE line:', err);
            }
          }
        }
      }
      refreshFiles();
    } catch (error) {
      setMessages((current) => [...current, { role: 'assistant', text: `Backend error: ${error.message}` }]);
    } finally {
      setBusy(false);
    }
  }


  async function handleFolder(path) {
    const data = await createFolder(path);
    setEvents([{ tool: 'folder', input: path, output: data.result }]);
    refreshFiles();
  }

  async function handleCommand(command, start) {
    const data = await runCommand(command, start);
    setEvents([{ tool: start ? 'start' : 'run', input: command, output: data.result }]);
  }

  async function handleOpen(path) {
    const data = await openFile(path);
    setEvents([{ tool: 'open', input: path, output: data.result }]);
  }

  function handleDebug(errorText) {
    handleSend(`I am getting this error. Debug it, list the error, inspect files, fix the code, and rerun the right build/test command:\n\n${errorText}`);
  }

  return (
    <ThemeProvider theme={theme}>
      <CssBaseline />
      <Box className="app-shell">
        <HeaderBar providerLabel={providerLabel} />
        <Box className="workspace">
          <Box className="sidebar">
            <Box className="sidebar-primary-nav">
              <Button startIcon={<AddIcon />} className="rail-action" onClick={() => { setMessages([]); setSessionId(null); }}>
                New chat
              </Button>
              <Button startIcon={<SearchIcon />} className="rail-action">Search</Button>
              <Button startIcon={<ExtensionIcon />} className="rail-action">Plugins</Button>
              <Button startIcon={<BoltIcon />} className="rail-action">Automations</Button>
              <Button startIcon={<SmartphoneIcon />} className="rail-action">Yukti mobile</Button>
            </Box>
            <Typography className="rail-section-label">Projects</Typography>
            <Box className="sidebar-tabs">
              <Button
                variant={sidebarTab === 'explorer' ? 'contained' : 'text'}
                color={sidebarTab === 'explorer' ? 'primary' : 'inherit'}
                startIcon={<FolderIcon />}
                onClick={() => setSidebarTab('explorer')}
                fullWidth
                className={`sidebar-tab-btn ${sidebarTab === 'explorer' ? 'active' : ''}`}
                sx={{
                  textTransform: 'none',
                  fontWeight: 600,
                  fontSize: 13,
                  py: 1,
                  borderRadius: 2,
                  justifyContent: 'center',
                  background: sidebarTab === 'explorer' ? undefined : 'transparent',
                  color: sidebarTab === 'explorer' ? '#ffffff' : 'rgba(255,255,255,0.6)',
                  '&:hover': {
                    background: sidebarTab === 'explorer' ? undefined : 'rgba(255,255,255,0.05)',
                    color: '#ffffff'
                  }
                }}
              >
                Explorer
              </Button>
              <Button
                variant={sidebarTab === 'settings' ? 'contained' : 'text'}
                color={sidebarTab === 'settings' ? 'primary' : 'inherit'}
                startIcon={<SettingsIcon />}
                onClick={() => setSidebarTab('settings')}
                fullWidth
                className={`sidebar-tab-btn ${sidebarTab === 'settings' ? 'active' : ''}`}
                sx={{
                  textTransform: 'none',
                  fontWeight: 600,
                  fontSize: 13,
                  py: 1,
                  borderRadius: 2,
                  justifyContent: 'center',
                  background: sidebarTab === 'settings' ? undefined : 'transparent',
                  color: sidebarTab === 'settings' ? '#ffffff' : 'rgba(255,255,255,0.6)',
                  '&:hover': {
                    background: sidebarTab === 'settings' ? undefined : 'rgba(255,255,255,0.05)',
                    color: '#ffffff'
                  }
                }}
              >
                Settings
              </Button>
            </Box>

            {sidebarTab === 'explorer' ? (
              <FileExplorer files={files} onRefresh={refreshFiles} onOpen={handleOpen} busy={busy} />
            ) : (
              <Stack spacing={2} sx={{ width: '100%' }}>
                <Paper variant="outlined" className="panel model-panel" sx={{ p: 2, display: 'flex', flexDirection: 'column', gap: 1.5 }}>
                  <Stack direction="row" alignItems="center" spacing={1}>
                    <SettingsIcon color="primary" fontSize="small" />
                    <Typography variant="subtitle2" sx={{ fontWeight: 600 }}>Model Settings</Typography>
                  </Stack>
                  <Typography variant="body2" color="text.secondary" sx={{ fontSize: 11 }}>
                    Select the active model or autonomous multi-agent pipeline.
                  </Typography>
                  <FormControl size="small" fullWidth>
                    <InputLabel id="provider-select-label">Active Model</InputLabel>
                    <Select
                      labelId="provider-select-label"
                      value={provider}
                      label="Active Model"
                      onChange={(event) => setProvider(event.target.value)}
                      disabled={busy}
                      sx={{ fontSize: 13 }}
                    >
                      {providers.map((item) => (
                        <MenuItem key={item.id} value={item.id} sx={{ fontSize: 13 }}>
                          {item.label}
                        </MenuItem>
                      ))}
                    </Select>
                  </FormControl>
                </Paper>

                <WorkspacePanel
                  key={workspace?.path || 'empty'}
                  workspace={workspace}
                  onSelect={handleWorkspace}
                  onBrowse={handleWorkspaceBrowse}
                  onReset={handleWorkspaceReset}
                  busy={busy}
                />
                <CreateFolderPanel onCreate={handleFolder} busy={busy} />
                <CommandPanel onRun={handleCommand} busy={busy} />
              </Stack>
            )}
            <Box className="sidebar-footer">
              <Button startIcon={<SettingsIcon />} className="rail-action" onClick={() => setSidebarTab('settings')}>
                Settings
              </Button>
            </Box>
          </Box>
          <ChatPanel messages={messages} busy={busy} onSend={handleSend} providerLabel={providerLabel} workspace={workspace} />
          <Box className="rightbar">
            <ToolActivity events={events} />
          </Box>
        </Box>
      </Box>
    </ThemeProvider>
  );
}
