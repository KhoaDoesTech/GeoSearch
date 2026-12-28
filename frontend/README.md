# GeoSearch web page

The page searches and shows the places of a GeoSearch server, and changes your own ones. It is made with React, TypeScript
and Vite.

It has no data of its own, so a server must be running, on this or another machine. Start one with a
[download](https://github.com/KhoaDoesTech/GeoSearch/releases/latest), with Docker, or from the folder
[`backend`](../backend/README.md). If you do not want to change the page, you do not need this folder: the server already
shows the page on its own address.

## Start it

This needs [Node.js 22.12](https://nodejs.org/en/download) or newer. Run these commands in this folder:

```bash
npm ci
npm run dev
```

Open <http://localhost:5173>. A change of the code appears in the browser at once. `Ctrl+C` stops the page, the server goes
on running. For another port, run `npm run dev -- --port 5174`.

## Settings

Both are optional. Copy [`.env.example`](.env.example) to `.env.local` in this folder and edit the copy, then start the page
again.

| Setting | Use it to |
| --- | --- |
| `GEOSEARCH_BACKEND_URL` | Work with a server on another address than <http://localhost:8080>. For `npm run dev` |
| `VITE_API_URL` | Build a page that is hosted on another address than the server. For `npm run build` |

Keys never belong here, because everything in the page is public. The key of VietMap is a setting of the server.

## Build and publish it

```bash
npm run build
```

The page is then in `dist`, as static files for any web server. There are two ways to publish it:

- **On the address of the server:** a reverse proxy serves the files and passes `/api`, `/scalar` and `/openapi` on to the
  server. [`geosearch.conf`](../packaging/nginx/geosearch.conf) is an example for Nginx.
- **On an address of its own:** set `VITE_API_URL` to the address of the server before the build, and
  `GEOSEARCH_ALLOWED_ORIGINS` to the address of the page in the settings of the server.

## Test it

```bash
npm test             # the tests
npm run typecheck    # the types
```

| Folder | Content |
| --- | --- |
| `src/features/` | One folder for each part of the page: search, your data, and the tools for developers |
| `src/shared/` | What several of them use, such as the calls of the API |
| `public/upload-worker.js` | Goes on sending a file when the page is closed |
