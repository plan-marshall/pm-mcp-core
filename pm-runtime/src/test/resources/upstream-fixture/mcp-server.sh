#!/bin/sh
# Fixture MCP server of the upstream pool tests: contract JSON-RPC lines and custom inspection methods.
while IFS= read -r line; do
  case "$line" in
    *'"method":"initialize"'*)
      /usr/bin/printf '%s\n' '{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-06-18","capabilities":{},"serverInfo":{"name":"upstream-fixture","version":"1.0.0"}}}'
      ;;
    *'"method":"fixture/argv"'*)
      /usr/bin/printf '{"jsonrpc":"2.0","id":1,"result":{"argv":"%s"}}\n' "$*"
      ;;
    *'"method":"fixture/env"'*)
      joined=$(/usr/bin/env | /usr/bin/tr '\n' ';')
      /usr/bin/printf '{"jsonrpc":"2.0","id":1,"result":{"env":"%s"}}\n' "$joined"
      ;;
    *'"method":"fixture/ping"'*)
      /usr/bin/printf '%s\n' '{"jsonrpc":"2.0","id":1,"result":{"pong":true}}'
      ;;
  esac
done
exit 0
