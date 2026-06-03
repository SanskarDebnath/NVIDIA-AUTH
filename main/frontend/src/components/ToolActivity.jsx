import React from 'react';
import { Chip, Paper, Stack, Typography } from '@mui/material';
import ArticleOutlinedIcon from '@mui/icons-material/ArticleOutlined';

export default function ToolActivity({ events }) {
  return (
    <Paper variant="outlined" className="outputs-panel tool-panel">
      <Stack direction="row" spacing={1} alignItems="center">
        <ArticleOutlinedIcon fontSize="small" />
        <Typography variant="subtitle2">Outputs</Typography>
      </Stack>
      {!events.length && (
        <Typography variant="body2" color="text.secondary">No artifacts yet</Typography>
      )}
      <Stack spacing={1}>
        {events.map((event, index) => (
          <div key={`${event.tool}-${index}`} className="tool-event">
            <Stack direction="row" alignItems="center" spacing={1}>
              <Chip size="small" label={event.tool} color="primary" variant="outlined" />
              <Typography variant="body2" className="tool-input">
                {event.input}
              </Typography>
            </Stack>
            <Typography component="pre" className="tool-output">
              {event.output}
            </Typography>
          </div>
        ))}
      </Stack>
      <div className="outputs-divider" />
      <Typography variant="subtitle2">Sources</Typography>
      <Typography variant="body2" color="text.secondary">No sources yet</Typography>
    </Paper>
  );
}
