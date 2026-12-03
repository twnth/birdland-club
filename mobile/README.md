# 버드랜드 클럽 모바일 앱

Flutter WebView 기반 iOS/Android 앱입니다. 웹의 내 모임, 라이브, 개인 탑스터 화면을 그대로 사용합니다. `BIRDLAND_URL`을 HTTPS로 배포한 웹 주소에 지정하면 앱이 그 주소를 엽니다.

## 개발

```sh
flutter pub get
flutter run -d ios --dart-define=BIRDLAND_URL=http://localhost:3000
```

Android 에뮬레이터의 localhost를 Mac에 연결하려면 `adb reverse tcp:3000 tcp:3000`, `adb reverse tcp:8080 tcp:8080`, `adb reverse tcp:7880 tcp:7880`을 먼저 실행합니다. 실기기에는 공개 HTTPS URL이 필요합니다.

- 공식 음악 링크는 외부 앱/브라우저로 엽니다.
- 탑스터 PNG 내보내기는 운영체제 공유 화면을 엽니다.
- 음성 대화 시 마이크 사용 권한을 요청합니다.
- 웹과 앱의 방 목록 및 탑스터를 이어 쓰려면 앱 안의 **기기 연결**에서 웹에서 발급한 일회용 코드를 입력합니다.
