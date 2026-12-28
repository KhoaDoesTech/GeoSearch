# Security

## Report a vulnerability

Use **Security > Report a vulnerability** on the GitHub page of this project. Do not open a public issue. Describe the
version, the steps and the effect.

Only the latest release gets security fixes.

## Run it safely

- Set `GEOSEARCH_ADMIN_KEY` to a long random value (`openssl rand -hex 32`) before others can reach the server. Without
  it, everyone who reaches the server can change the places. Web pages of other sites are refused, except those in
  `GEOSEARCH_ALLOWED_ORIGINS`.
- Reading needs no key: everyone who can reach the server can search and read every column of a place by its id. Do not
  load columns that users must not see.
- Everyone who can search also uses up your VietMap quota: let only your own backend reach the server, or lower
  `GEOSEARCH_API_REQUESTS_PER_MINUTE`.
- Never put the admin key or the VietMap key into a web page or an app for iOS or Android: everyone can read it there.
- Put a reverse proxy with HTTPS in front, and set `SERVER_FORWARD_HEADERS_STRATEGY=native` so that the request limit
  counts the real clients. The proxy must overwrite `X-Forwarded-For`.
- Keep `.env` out of version control. Docker and Kubernetes secrets in `/run/secrets` work too.
