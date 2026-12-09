# FinPilot frontend

React and TypeScript single-page app built with Vite and Tailwind CSS.

## Run locally

Start the identity and wallet services, then from this directory run:

```bash
npm install
npm run dev
```

The Vite server proxies `/api/auth` to `http://localhost:8080` and `/api/wallet` to `http://localhost:8081`. Optional API origin configuration is in `.env.example`; leave it empty to use the proxy.

## Routes

- `/login` — sign in with the identity API
- `/register` — create an account
- `/dashboard` — protected wallet balance and recent activity
- `/transfer` — review and confirm a simulated wallet transfer

The JWT is held in `sessionStorage` for the current browser tab. The API types and request helpers are in `src/api/client.ts`.
