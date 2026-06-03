const API_BASE = 'http://127.0.0.1:8080/api';

async function request(path, options = {}) {
  const response = await fetch(`${API_BASE}${path}`, {
    headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
    ...options,
  });
  if (!response.ok) {
    throw new Error(await response.text());
  }
  return response.json();
}

export function getProviders() {
  return request('/providers');
}

export function getFiles(pattern = '*') {
  return request(`/files?pattern=${encodeURIComponent(pattern)}`);
}

export function getWorkspace() {
  return request('/workspace');
}

export function setWorkspace(path) {
  return request('/workspace', {
    method: 'POST',
    body: JSON.stringify({ path }),
  });
}

export function resetWorkspace() {
  return request('/workspace/reset', {
    method: 'POST',
  });
}

export function chooseWorkspace() {
  return request('/workspace/choose', {
    method: 'POST',
  });
}

export function browseWorkspace(path = '') {
  return request(`/workspace/browse?path=${encodeURIComponent(path)}`);
}


export function sendChat(payload) {
  return request('/chat', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function createFolder(path) {
  return request('/folder', {
    method: 'POST',
    body: JSON.stringify({ path }),
  });
}

export function runCommand(command, start = false) {
  return request('/command', {
    method: 'POST',
    body: JSON.stringify({ command, start }),
  });
}

export function openFile(path) {
  return request('/open', {
    method: 'POST',
    body: JSON.stringify({ path }),
  });
}
