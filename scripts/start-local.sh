#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
docker compose up -d --build
printf '\n서버가 준비되기를 기다리는 중...\n'
for attempt in {1..60}; do
  if curl --silent --fail http://localhost:8080/api/v1/health >/dev/null && curl --silent --fail http://localhost:3000 >/dev/null; then
    printf '\n준비 완료: http://localhost:3000\n'
    printf '모임장과 참가자를 테스트하려면 일반 창과 시크릿 창을 각각 사용하세요.\n'
    exit 0
  fi
  sleep 2
done
printf '\n서버 준비 시간이 초과되었습니다. docker compose logs api web livekit 를 확인하세요.\n' >&2
exit 1
