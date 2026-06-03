import React, { useEffect, useRef, useState } from 'react';
import { Button, Chip, IconButton, Paper, Stack, TextField, Tooltip, Typography } from '@mui/material';
import SendIcon from '@mui/icons-material/Send';
import ContentCopyIcon from '@mui/icons-material/ContentCopy';
import CheckIcon from '@mui/icons-material/Check';
import AddIcon from '@mui/icons-material/Add';
import CloseIcon from '@mui/icons-material/Close';
import ImageIcon from '@mui/icons-material/Image';

function CodeBlock({ language, code }) {
  const [copied, setCopied] = useState(false);

  const handleCopy = () => {
    navigator.clipboard.writeText(code);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  return (
    <div className="code-block-container">
      <div className="code-block-header">
        <span className="code-block-lang">{language || 'code'}</span>
        <Button
          size="small"
          startIcon={copied ? <CheckIcon sx={{ fontSize: 13 }} /> : <ContentCopyIcon sx={{ fontSize: 13 }} />}
          onClick={handleCopy}
          className="code-copy-btn"
          sx={{
            color: copied ? '#14b8a6' : '#9ca3af',
            textTransform: 'none',
            fontSize: 11,
            py: 0.25,
            minWidth: 0,
            '&:hover': {
              color: '#ffffff',
              background: 'rgba(255, 255, 255, 0.05)'
            }
          }}
        >
          {copied ? 'Copied' : 'Copy'}
        </Button>
      </div>
      <pre className="code-block-body">
        <code>{code}</code>
      </pre>
    </div>
  );
}

function renderInlineMarkdown(text) {
  if (!text) return '';
  const regex = /(`[^`]+`|\*\*[^*]+\*\*)/g;
  const parts = text.split(regex);
  
  return parts.map((part, index) => {
    if (part.startsWith('`') && part.endsWith('`')) {
      return (
        <code key={index} className="inline-code">
          {part.slice(1, -1)}
        </code>
      );
    }
    if (part.startsWith('**') && part.endsWith('**')) {
      return (
        <strong key={index} style={{ fontWeight: 800, color: '#ffffff' }}>
          {part.slice(2, -2)}
        </strong>
      );
    }
    return part;
  });
}

function renderTextSegment(text) {
  const lines = text.split('\n');
  const elements = [];
  let keyIdx = 0;
  
  let currentList = null; // 'ul' | 'ol'
  let listItems = [];
  
  function flushList() {
    if (!currentList) return;
    const items = [...listItems];
    const type = currentList;
    listItems = [];
    currentList = null;
    
    if (type === 'ul') {
      elements.push(
        <ul key={`ul-${keyIdx++}`} className="markdown-ul">
          {items.map((it, idx) => (
            <li key={idx} className="markdown-li">
              {renderInlineMarkdown(it)}
            </li>
          ))}
        </ul>
      );
    } else {
      elements.push(
        <ol key={`ol-${keyIdx++}`} className="markdown-ol">
          {items.map((it, idx) => (
            <li key={idx} className="markdown-li">
              {renderInlineMarkdown(it)}
            </li>
          ))}
        </ol>
      );
    }
  }
  
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    
    // Headers
    if (line.startsWith('# ')) {
      flushList();
      elements.push(
        <Typography key={keyIdx++} variant="h5" className="markdown-h1">
          {renderInlineMarkdown(line.slice(2))}
        </Typography>
      );
      continue;
    }
    if (line.startsWith('## ')) {
      flushList();
      elements.push(
        <Typography key={keyIdx++} variant="h6" className="markdown-h2">
          {renderInlineMarkdown(line.slice(3))}
        </Typography>
      );
      continue;
    }
    if (line.startsWith('### ')) {
      flushList();
      elements.push(
        <Typography key={keyIdx++} variant="subtitle1" className="markdown-h3">
          {renderInlineMarkdown(line.slice(4))}
        </Typography>
      );
      continue;
    }
    
    // Blockquote
    if (line.startsWith('> ')) {
      flushList();
      elements.push(
        <div key={keyIdx++} className="markdown-blockquote">
          {renderInlineMarkdown(line.slice(2))}
        </div>
      );
      continue;
    }
    
    // Bullet list
    const bulletMatch = line.match(/^(\s*)[-*]\s+(.*)$/);
    if (bulletMatch) {
      if (currentList && currentList !== 'ul') {
        flushList();
      }
      currentList = 'ul';
      listItems.push(bulletMatch[2]);
      continue;
    }
    
    // Numbered list
    const numMatch = line.match(/^(\s*)\d+\.\s+(.*)$/);
    if (numMatch) {
      if (currentList && currentList !== 'ol') {
        flushList();
      }
      currentList = 'ol';
      listItems.push(numMatch[2]);
      continue;
    }
    
    // Empty line
    if (line.trim() === '') {
      flushList();
      elements.push(<div key={keyIdx++} className="markdown-paragraph-spacer" />);
      continue;
    }
    
    // Regular paragraph
    flushList();
    elements.push(
      <Typography key={keyIdx++} variant="body2" className="markdown-paragraph">
        {renderInlineMarkdown(line)}
      </Typography>
    );
  }
  
  flushList();
  return elements;
}

function parseMarkdown(text) {
  if (!text) return [];
  
  const parts = [];
  let currentIndex = 0;
  
  while (currentIndex < text.length) {
    const codeBlockStart = text.indexOf('```', currentIndex);
    if (codeBlockStart === -1) {
      parts.push({
        type: 'text',
        content: text.slice(currentIndex)
      });
      break;
    }
    
    if (codeBlockStart > currentIndex) {
      parts.push({
        type: 'text',
        content: text.slice(currentIndex, codeBlockStart)
      });
    }
    
    const codeBlockEnd = text.indexOf('```', codeBlockStart + 3);
    if (codeBlockEnd === -1) {
      const codeBlockContent = text.slice(codeBlockStart + 3);
      const firstNewLine = codeBlockContent.indexOf('\n');
      let lang = 'text';
      let code = codeBlockContent;
      if (firstNewLine !== -1) {
        const potentialLang = codeBlockContent.slice(0, firstNewLine).trim();
        if (potentialLang && potentialLang.length < 15 && !potentialLang.includes(' ') && !potentialLang.includes('\n')) {
          lang = potentialLang;
          code = codeBlockContent.slice(firstNewLine + 1);
        }
      }
      parts.push({
        type: 'code',
        language: lang,
        code: code
      });
      break;
    }
    
    const codeBlockContent = text.slice(codeBlockStart + 3, codeBlockEnd);
    const firstNewLine = codeBlockContent.indexOf('\n');
    let lang = 'text';
    let code = codeBlockContent;
    if (firstNewLine !== -1) {
      const potentialLang = codeBlockContent.slice(0, firstNewLine).trim();
      if (potentialLang && potentialLang.length < 15 && !potentialLang.includes(' ') && !potentialLang.includes('\n')) {
        lang = potentialLang;
        code = codeBlockContent.slice(firstNewLine + 1);
      }
    }
    
    parts.push({
      type: 'code',
      language: lang,
      code: code
    });
    
    currentIndex = codeBlockEnd + 3;
  }
  
  return parts;
}

function Markdown({ text }) {
  const segments = parseMarkdown(text);
  return (
    <div className="markdown-body">
      {segments.map((segment, index) => {
        if (segment.type === 'code') {
          return (
            <CodeBlock
              key={index}
              language={segment.language}
              code={segment.code}
            />
          );
        }
        return (
          <div key={index} className="text-segment">
            {renderTextSegment(segment.content)}
          </div>
        );
      })}
    </div>
  );
}

function ToolMessage({ message }) {
  const [expanded, setExpanded] = useState(false);
  const hasOutput = message.output && message.output.trim().length > 0;
  
  return (
    <div className="message message-tool">
      <Stack direction="row" alignItems="center" justifyContent="space-between" spacing={1.5} sx={{ width: '100%' }}>
        <Stack direction="row" alignItems="center" spacing={1.5}>
          <span className="tool-chip">tool:{message.tool}</span>
          <Typography variant="body2" className="tool-input-text" title={message.input}>
            {message.input}
          </Typography>
        </Stack>
        {hasOutput && (
          <Button 
            variant="text" 
            size="small" 
            onClick={() => setExpanded(!expanded)}
            sx={{ 
              fontSize: 11, 
              color: 'secondary.light',
              textTransform: 'none',
              py: 0.25,
              '&:hover': { background: 'rgba(20, 184, 166, 0.08)' } 
            }}
          >
            {expanded ? 'Collapse Logs' : 'View Logs'}
          </Button>
        )}
      </Stack>
      {expanded && hasOutput && (
        <Typography component="pre" className="tool-output-block">
          {message.output}
        </Typography>
      )}
    </div>
  );
}

function parseMessage(text) {
  if (!text) return { thinking: '', body: '' };
  
  const thinkStart = text.indexOf('<think>');
  const thinkEnd = text.indexOf('</think>');
  
  if (thinkStart !== -1 && thinkEnd !== -1 && thinkEnd > thinkStart) {
    const thinking = text.slice(thinkStart + 7, thinkEnd).trim();
    const body = text.slice(thinkEnd + 8).trim();
    return { thinking, body };
  }
  
  if (thinkStart !== -1 && thinkEnd === -1) {
    const thinking = text.slice(thinkStart + 7).trim();
    return { thinking, body: '', isStillThinking: true };
  }
  
  return { thinking: '', body: text };
}

function Message({ message }) {
  const isUser = message.role === 'user';
  const [thinkExpanded, setThinkExpanded] = useState(false);

  const { thinking, body, isStillThinking } = parseMessage(message.text);
  
  useEffect(() => {
    if (isStillThinking) {
      setThinkExpanded(true);
    }
  }, [isStillThinking]);

  if (isUser) {
    return (
      <div className="message message-user">
        <Typography className="message-label">You</Typography>
        <div className="message-body">
          <Markdown text={message.text} />
          {message.attachments?.length > 0 && (
            <div className="message-attachments">
              {message.attachments.map((attachment, index) => (
                <div key={`${attachment.name}-${index}`} className="message-attachment">
                  {attachment.type?.startsWith('image/') ? (
                    <img src={attachment.dataUrl} alt={attachment.name} />
                  ) : (
                    <ImageIcon fontSize="small" />
                  )}
                  <span>{attachment.name}</span>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    );
  }

  const hasThinking = thinking.length > 0;

  return (
    <div className="message message-agent">
      <Typography className="message-label">Yukti Playbox</Typography>
      
      {hasThinking && (
        <div className="thinking-block">
          <Stack 
            direction="row" 
            alignItems="center" 
            spacing={1} 
            onClick={() => setThinkExpanded(!thinkExpanded)}
            className="thinking-header"
            sx={{ cursor: 'pointer', mb: thinkExpanded ? 1 : 0 }}
          >
            <span className="thinking-icon">🧠</span>
            <Typography variant="body2" sx={{ fontWeight: 700, color: 'primary.light', fontSize: 12 }}>
              {isStillThinking ? 'Thinking...' : 'Thinking Process'}
            </Typography>
            <span className="thinking-arrow" style={{ transform: thinkExpanded ? 'rotate(90deg)' : 'rotate(0deg)', fontSize: '9px', color: 'rgba(255,255,255,0.4)', transition: 'transform 0.2s ease', display: 'inline-block' }}>
              ▶
            </span>
          </Stack>
          {thinkExpanded && (
            <Typography component="pre" className="thinking-body-text">
              {thinking}
            </Typography>
          )}
        </div>
      )}

      {body.length > 0 && (
        <div className="message-body">
          <Markdown text={body} />
        </div>
      )}
    </div>
  );
}

function fileToAttachment(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve({
      name: file.name,
      type: file.type || 'application/octet-stream',
      dataUrl: reader.result,
    });
    reader.onerror = reject;
    reader.readAsDataURL(file);
  });
}

export default function ChatPanel({ messages, busy, onSend, providerLabel, workspace }) {
  const [input, setInput] = useState('');
  const [attachments, setAttachments] = useState([]);
  const listRef = useRef(null);
  const fileInputRef = useRef(null);

  useEffect(() => {
    listRef.current?.scrollTo({ top: listRef.current.scrollHeight, behavior: 'smooth' });
  }, [messages, busy]);

  function submit() {
    const clean = input.trim();
    if (!clean && attachments.length === 0) return;
    setInput('');
    const outgoingAttachments = attachments;
    setAttachments([]);
    onSend(clean, outgoingAttachments);
  }

  async function handleFiles(event) {
    const files = Array.from(event.target.files || []);
    event.target.value = '';
    if (files.length === 0) return;
    const next = await Promise.all(files.slice(0, 4).map(fileToAttachment));
    setAttachments((current) => [...current, ...next].slice(0, 4));
  }

  function removeAttachment(index) {
    setAttachments((current) => current.filter((_, itemIndex) => itemIndex !== index));
  }

  const isEmpty = messages.length === 0;

  return (
    <Paper variant="outlined" className={`chat-panel ${isEmpty ? 'chat-panel-empty' : ''}`}>
      <div ref={listRef} className="message-list">
        {isEmpty ? (
          <div className="empty-state">
            <Typography variant="h3" className="empty-title">What should we work on?</Typography>
            <Typography className="empty-subtitle">
              {providerLabel || 'Autonomous Multi-Agent'} is ready for code, files, commands, and screenshots.
            </Typography>
          </div>
        ) : (
          messages.map((message, index) => {
            if (message.isTool) {
              return <ToolMessage key={`tool-${index}`} message={message} />;
            }
            return (
              <Message
                key={`${message.role}-${index}`}
                message={message}
              />
            );
          })
        )}

        {busy && (
          <div className="message message-agent thinking-bubble">
            <Typography className="message-label">Yukti Playbox</Typography>
            <Stack direction="row" spacing={1.5} alignItems="center">
              <div className="typing-indicator">
                <div className="typing-dot"></div>
                <div className="typing-dot"></div>
                <div className="typing-dot"></div>
              </div>
              <Typography variant="body2" sx={{ fontStyle: 'italic', color: 'text.secondary', fontSize: 13 }}>
                Yukti Playbox is working...
              </Typography>
            </Stack>
          </div>
        )}
      </div>
      <div className="composer-shell">
        {attachments.length > 0 && (
          <div className="attachment-strip">
            {attachments.map((attachment, index) => (
              <div key={`${attachment.name}-${index}`} className="attachment-preview">
                {attachment.type?.startsWith('image/') ? (
                  <img src={attachment.dataUrl} alt={attachment.name} />
                ) : (
                  <ImageIcon fontSize="small" />
                )}
                <span>{attachment.name}</span>
                <IconButton size="small" onClick={() => removeAttachment(index)} aria-label={`Remove ${attachment.name}`}>
                  <CloseIcon fontSize="inherit" />
                </IconButton>
              </div>
            ))}
          </div>
        )}
        <Stack direction="row" spacing={1} className="composer">
        <input
          ref={fileInputRef}
          type="file"
          accept="image/png,image/jpeg,image/webp,image/gif"
          multiple
          hidden
          onChange={handleFiles}
        />
        <Tooltip title="Add screenshot">
          <IconButton className="composer-icon-btn" onClick={() => fileInputRef.current?.click()} disabled={busy}>
            <AddIcon />
          </IconButton>
        </Tooltip>
        <TextField
          multiline
          minRows={1}
          maxRows={5}
          fullWidth
          placeholder="Do anything"
          value={input}
          onChange={(event) => setInput(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.shiftKey) {
              event.preventDefault();
              submit();
            }
          }}
          disabled={busy}
        />
        <Chip className="workspace-chip" size="small" label={workspace?.path?.split(/[\\/]/).pop() || 'workspace'} />
        <Tooltip title="Send">
          <IconButton className="send-icon-btn" onClick={submit} disabled={busy || (!input.trim() && attachments.length === 0)}>
            <SendIcon />
          </IconButton>
        </Tooltip>
      </Stack>
      </div>
    </Paper>
  );
}
