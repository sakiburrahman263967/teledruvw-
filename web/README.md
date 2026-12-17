# Teledruvw Web

Personal Telegram cloud drive running 100% in the browser with React, TypeScript, Vite, and GramJS (MTProto over WebSocket).

- **No backend required**: Your Telegram API ID, API Hash, and session string stay in browser `localStorage` and are sent only to official Telegram servers.
- **Deploy-ready for Vercel**: Includes `vercel.json` with SPA rewrites (`/(.*) -> /index.html`).

## Run locally

```bash
cd web
npm install
npm run dev
```

Build for production:

```bash
cd web
npm run build
```

## Deploy to Vercel

1. **GitHub + Vercel**: Import this repository in Vercel, set **Root Directory** to `web`, and click **Deploy**.
2. **Vercel CLI**:
   ```bash
   cd web
   npx vercel --prod
   ```
