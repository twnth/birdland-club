# API

기본 주소: `/api/v1`. 오류는 `{ "error": "사용자에게 보여줄 메시지" }` 형식입니다. 인증은 방별 HttpOnly 쿠키로 자동 전송됩니다.

| 메서드 | 경로 | 입력 또는 응답 | 권한 |
|---|---|---|---|
| POST | `/rooms` | `{topic,description?,displayName,maxParticipants?,scheduledAt?}` → `{roomId,inviteCode}` | 공개, 요청 제한 |
| GET | `/rooms/mine` | 현재 프로필에 연결된 비공개 방 목록 | 프로필 쿠키 자동 생성 |
| GET | `/invites/{code}` | 방의 공개 소개 | 초대 코드 소지자 |
| POST | `/rooms/join` | `{inviteCode,displayName}` → `{roomId}` | 초대 코드 소지자 |
| GET | `/rooms/{id}` | 방, 나, 참가자, 제출 수, 내 곡, 라이브 세션 | 참가자 |
| GET | `/rooms/{id}/participants` | 참가자 목록 | 참가자 |
| DELETE | `/rooms/{id}/participants/{participantId}` | 참가자 내보내기 | 호스트 |
| PUT | `/rooms/{id}/submissions/me` | `{trackTitle,artistName,officialUrl,storyNote?}` | 참가자, OPEN |
| GET | `/rooms/{id}/submissions` | 대기실: 수와 내 곡. 라이브: 미재생 후보 | 참가자 |
| POST | `/rooms/{id}/lock` | 제출 마감 | 호스트 |
| POST | `/rooms/{id}/start` | 첫 곡 선택, 최소 2곡 | 호스트 |
| GET | `/rooms/{id}/session` | 현재 세션 | 참가자 |
| POST | `/rooms/{id}/session/phase` | 감상→이야기→다음 곡 선택 | 호스트 또는 현재 선곡자 |
| POST | `/rooms/{id}/session/next` | `{submissionId,expectedVersion,override?}` | 현재 선곡자, 명시적 호스트 override |
| POST | `/rooms/{id}/finish` | 마지막 이야기 후 종료 | 호스트 |
| GET | `/rooms/{id}/summary` | 실제 곡 순서 | 참가자 |
| POST | `/rooms/{id}/voice-token` | `{url,token}`. 설정 없으면 503 | 참가자 |
| GET | `/albums/search?q=...` | MusicBrainz 앨범 검색, 커버·아티스트·발매 연도 | 공개 |
| GET | `/albums/{id}` | 캐시된 앨범 정보 | 공개 |
| GET | `/albums/{id}/covers` | 다른 발매판 표지 목록 | 공개 |
| GET | `/topsters/me` | 내 개인 탑스터, 없으면 빈 3×3 | 프로필 쿠키 자동 생성 |
| POST | `/topsters` | `{title,gridSize,items:[{albumId,position,coverReleaseId?}]}` | 프로필 |
| GET | `/topsters/{id}` | 저장된 개인 탑스터 | 소유 프로필 |
| PATCH | `/topsters/{id}` | 제목·크기·앨범 배치 교체 | 소유 프로필 |
| DELETE | `/topsters/{id}` | 개인 탑스터 삭제 | 소유 프로필 |
| POST | `/profile/recovery-code` | 일회용 `{code}` | 프로필 |
| POST | `/profile/link` | `{code}`로 다른 기기의 프로필 연결 | 코드 소지자, 요청 제한 |

`/ws/rooms/{id}`는 방 쿠키로 인증하는 WebSocket입니다. 메시지는 `{type,roomId,eventId,occurredAt,sessionVersion,payload}`이며 수신 후 `GET /rooms/{id}`를 다시 호출합니다. 현재 이벤트는 `ROOM_PARTICIPANTS_CHANGED`, `SUBMISSION_COUNT_CHANGED`, `SUBMISSIONS_LOCKED`, `SESSION_STARTED`, `PHASE_CHANGED`, `TRACK_CHANGED`, `HOST_OVERRIDE`, `SESSION_FINISHED`입니다.

다음 곡 선택 중 버전 충돌, 이미 재생한 곡, 다른 방의 곡은 `409 Conflict`입니다. 참가자 권한이 없으면 `403`, 쿠키가 없으면 `401`입니다.

이전 곡 직접 입력형 `/profile/topster` API는 기존 데이터 접근을 위해 남겨두었지만 새 화면에서는 사용하지 않습니다. 새 탑스터에는 MusicBrainz 앨범 ID와 칸 위치가 저장되고, 같은 앨범을 두 번 넣을 수 없습니다.
