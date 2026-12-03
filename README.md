# 버드랜드 클럽 (BIRDLAND CLUB)

내 모임 목록에서 방을 오가고, 한 가지 음악 주제로 모여 선곡 릴레이를 진행하며, 개인 탑스터에 취향을 모으는 음악 플랫폼입니다. 음악은 참가자가 공식 서비스 링크에서 각자 재생합니다.

## 로컬 테스트: 한 번에 실행

Docker Desktop을 켠 뒤 아래 명령만 실행합니다. Java, Node.js, LiveKit 계정이나 키를 별도로 준비할 필요가 없습니다.

```sh
cd /Users/onigiriman/workspace/birdland-club
./scripts/start-local.sh
```

준비 완료 메시지가 나오면 Mac에서는 `http://localhost:3000`, 같은 Wi-Fi의 다른 기기에서는 `http://192.168.219.115:3000`을 엽니다. 현재 Wi-Fi 주소가 바뀌면 `livekit.local.yaml`의 `rtc.node_ip`도 새 주소로 바꿔 주세요. 종료할 때는:

```sh
./scripts/stop-local.sh
```

스크립트는 PostgreSQL, API, 웹, LiveKit 음성 서버를 함께 시작합니다. PostgreSQL은 Docker 내부에서만 접근하므로 Mac의 기존 5432 포트와 충돌하지 않습니다. 로컬 음성 서버는 [LiveKit 공식 개발 모드](https://docs.livekit.io/transport/self-hosting/local/)의 테스트 키를 사용합니다. 이 키는 이 컴퓨터에서만 테스트할 때 쓰며 배포에 사용하면 안 됩니다.

첫 화면은 **내 모임**입니다. 방제, 상태, 인원과 제출 현황이 표시됩니다. 방 목록은 공개 검색이 아니라 내가 만들거나 참여한 비공개 모임만 보여줍니다. **탑스터**에서는 MusicBrainz에서 앨범을 검색해 3×3, 4×4, 5×5 격자에 배치하고 저장·PNG 내보내기를 할 수 있습니다. 앨범 표지는 Cover Art Archive에서 불러오며, 파일을 직접 올릴 필요가 없습니다. **기기 연결**에서 만든 일회용 코드로 웹과 앱의 내 방 목록 및 개인 탑스터를 공유할 수 있습니다.

모임장과 참가자를 혼자 시험하려면 일반 창과 시크릿 창을 각각 사용하세요. 두 창의 음성 대화를 확인할 때는 같은 기기의 울림을 피하도록 한쪽 마이크나 스피커를 끄는 편이 좋습니다. 브라우저에서 마이크 권한을 허용해야 음성이 연결됩니다. 웹 방장에게는 **탭 오디오 공유** 버튼도 표시됩니다. 방장이 공식 음악 서비스 탭을 골라 공유하면 그 탭의 오디오 트랙만 LiveKit 방에 전달됩니다. Chrome/Edge 데스크톱에서 오디오 포함 탭 공유를 선택해야 하며, 브라우저·서비스 보호 설정에 따라 소리가 캡처되지 않을 수 있습니다.

## 별도 개발 실행

Docker 안에서 전체를 실행하는 대신 서버를 직접 띄우려면 Java 21과 Node.js 20 이상이 필요합니다. `docker compose up -d db livekit`, `cd api && ./gradlew bootRun`, `cd web && npm install && npm run dev` 순서로 실행합니다. API에는 `LIVEKIT_URL=ws://localhost:7880`, `LIVEKIT_API_KEY=devkey`, `LIVEKIT_API_SECRET=secret`을 지정해야 합니다.

공유 환경이나 배포에서는 DB 비밀번호, `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`, `WEB_ORIGIN`, `NEXT_PUBLIC_API_URL`, `SECURE_COOKIE=true`를 별도로 설정해야 합니다. LiveKit도 운영용 자격 증명과 TLS 주소가 필요합니다.

## 모바일 앱

`mobile/`은 같은 웹 화면을 사용하는 Flutter iOS/Android 앱입니다. 공식 음악 링크는 외부 브라우저/앱에서 열고, 탑스터 PNG는 시스템 공유 화면으로 보냅니다. 기본 주소 `http://localhost:3000`은 iOS 시뮬레이터 또는 `adb reverse`를 설정한 Android 에뮬레이터의 로컬 테스트용입니다.

```sh
cd mobile
flutter pub get
flutter run -d ios
```

Android 에뮬레이터에서는 실행 전에 `adb reverse tcp:3000 tcp:3000`, `adb reverse tcp:8080 tcp:8080`, `adb reverse tcp:7880 tcp:7880`을 설정합니다. 이 방식은 HTTP 확인용이며 WebRTC 음성은 UDP 연결 조건에 따라 제한될 수 있습니다. 실제 기기와 출시용 빌드는 HTTPS로 배포한 웹 주소를 `flutter run --dart-define=BIRDLAND_URL=https://your-domain.example`처럼 지정합니다. 마이크 권한은 앱과 웹뷰에서 요청합니다. 앱스토어 제출과 실기기 음성 검증은 별도 단계입니다.

## 기본 흐름

1. 모임장이 주제와 닉네임으로 방을 만들고 초대 링크를 복사합니다.
2. 참가자는 링크를 열고 닉네임으로 참여한 뒤 공식 음악 링크와 곡 정보를 제출합니다.
3. 모임장이 제출을 마감하고 시작합니다. 서버가 첫 곡을 한 번 무작위로 정합니다.
4. 현재 곡을 각자의 공식 서비스에서 듣고, 선곡자가 이야기한 다음 미재생 곡 중 다음 곡을 고릅니다.
5. 마지막 곡의 이야기까지 마친 후 모임장이 종료합니다. 실제 재생 순서를 요약에서 확인합니다.
6. 방 목록에서 지난 모임을 다시 열거나 개인 탑스터에 원하는 앨범을 검색해 배치합니다.

## 앨범 데이터와 이미지

API 서버가 MusicBrainz 릴리스 그룹을 검색하며 요청 간격을 서버 단위로 최소 1.1초 벌립니다. `MUSICBRAINZ_USER_AGENT`를 배포 시 실제 연락 가능한 주소가 포함된 값으로 설정하세요. 검색 결과는 하루 동안 PostgreSQL에 캐싱합니다. 앨범 표지는 Cover Art Archive 주소만 저장하고 이미지 파일은 서버에 저장하지 않습니다. 표지가 없는 앨범은 기본 이미지로 표시되며, 편집 화면에서 다른 발매판 표지를 고를 수 있습니다.

PNG 내보내기는 브라우저가 제공처의 CORS 정책에 따라 읽을 수 있는 이미지만 포함합니다. 읽을 수 없는 표지는 기본 배경과 앨범명으로 처리하고 사용자에게 알립니다. Cover Art Archive의 공개 접근은 표지 저작권의 일괄 이용 허락을 의미하지 않습니다. 공유·상업 이용은 해당 권리 조건을 확인해야 합니다.

## 검증

```sh
cd web && npm run build
cd ../api && ./gradlew test
```

PostgreSQL 통합 검증에는 Docker가 필요합니다. API와 DB가 실행된 상태에서 서로 다른 브라우저 프로필로 접속하면 쿠키가 분리되어 다중 참가자 흐름을 확인할 수 있습니다.

## 주의

음악 탭 오디오 공유는 브라우저가 허용한 오디오를 실시간 전달하며 서버에 음원 파일이나 녹음물을 저장하지 않습니다. 복제 방지나 DRM, 음소거 상태를 우회하지 않습니다. 공유할 음악에 필요한 권리와 해당 서비스 정책을 확인하세요. LiveKit 토큰은 방장에게만 `screen_share_audio` 게시를 허용하고 참가자는 마이크 음성만 게시할 수 있습니다. `Birdland` 명칭은 출시 전에 상표, 도메인, 스토어 사용 가능성을 확인해야 합니다.
