# ADR-004: Scoped Local Read-Only MCP Interoperability

- **Status:** Accepted
- **Context:** External MCP clients should only access OpenSanum when explicitly enabled by the user in the `connected` flavor.
- **Decision:** `LocalMcpServer` binds `127.0.0.1` only, requires a 256-bit ephemeral Bearer token (15-min expiry), rejects `Origin` headers, delegates to `:core:application` `McpRequestHandler`, exposes only `get_model_status` by default, and stops automatically when the app locks.
- **Consequences:** Strictly `offline` builds contain zero HTTP listener code or `INTERNET` permission.
