# 공유 캘린더 (Shared Calendar Sync) — Android

지인끼리 **자기 캘린더를 골라(여러 개 가능)** 공유하고, 그 캘린더가 바뀌면 **자동으로 동기화**되는 안드로이드 앱입니다. 공유 일정은 네이버 캘린더를 참고한 월간 캘린더 형태로 보입니다.
Kotlin + Jetpack Compose(Material 3) + Firebase Auth/Firestore + WorkManager로 만들었습니다.

- **읽는 정보(최소 수집)**: 선택한 캘린더들의 일정에서 `제목`, `시작/종료 시간`, `종일 여부`만 읽습니다.
  일정 설명(description), 장소(location), 참석자(attendees)는 아예 읽지 않습니다.
- **조회 범위**: 오늘 기준 **최근 1년 ~ 앞으로 1년** 일정을 가져옵니다. `CalendarContract.Instances`로 조회하므로 반복 일정은 회차별로 펼쳐져 공유됩니다. 범위를 벗어난 과거 일정은 동기화 때 서버에서도 정리됩니다.
- **동기화 방식**
  1. 캘린더가 바뀌면 즉시(OS 배치 정책 안에서) 자동 동기화 — WorkManager `addContentUriTrigger(CalendarContract.Events.CONTENT_URI)` + OneTimeWorkRequest, 실행이 끝나면 Worker가 스스로 다음 트리거를 다시 겁니다.
  2. 15분마다 백업 동기화 — WorkManager `PeriodicWorkRequest` (WorkManager 최소 주기 15분)
- **서버 규칙**: Firestore 보안 규칙(`firebase/firestore.rules`)으로 그룹 멤버만 일정을 읽을 수 있고, 일정 만들기/수정/삭제는 작성자 본인(`ownerUid == request.auth.uid`)만 할 수 있습니다.
- **추억 앨범(사진·메모)**: 날짜를 누르면 그날 상세 아래 **추억** 영역에서 사진과 짧은 메모(500자 이내)를 남길 수 있습니다. 메모가 있는 날짜는 달력에 주황 점으로 표시됩니다. 사진은 Photo Picker로 고르고 긴 변 1280px 이하·약 450KB 이하 JPEG로 압축해 base64로 Firestore 문서에 저장합니다(별도 Storage 불필요). 수정/삭제는 작성자 본인만 할 수 있고, 그룹을 나가면 내가 남긴 메모도 함께 삭제됩니다.
- **중복 방지**: 일정 문서 ID가 `{uid}_{calendarId}_{eventId}_{startMillis}`로 고정되어 같은 일정은 몇 번 동기화해도 문서 하나로만 유지되고, 로컬에 없는 문서는 동기화 때 정리됩니다. 화면에서도 문서 ID/일정 키 기준으로 한 번 더 중복을 제거해 보여줍니다.
- **오프라인 캐시**: Firestore 영구 캐시(persistent cache)를 명시적으로 켜서, 마지막으로 동기화된 그룹/일정이 오프라인에서도 그대로 보입니다.

> 이 프로젝트는 Android Studio에서 열어 `google-services.json`만 넣고 빌드하면 APK가 나오도록 구성되어 있습니다.
> (만든 환경에는 Android SDK/Java가 없어 실제 빌드는 Android Studio에서 처음 하게 됩니다.)

---

## 1. 준비물

| 항목 | 설명 |
|---|---|
| 안드로이드 스튜디오 | 최신 버전 권장 (Ladybug 2024.2.1 이상 / AGP 8.7.3, Gradle 8.10.2, JDK 17 이상 사용) |
| 구글 계정 | Firebase 콘솔(https://console.firebase.google.com) 접속용 |
| 안드로이드 폰 | Android 8.0(API 26) 이상 |

 프로젝트에 포함된 빌드 설정:

- Kotlin 2.0.21, Android Gradle Plugin 8.7.3, Gradle 8.10.2 (wrapper 포함)
- `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`
- 패키지(applicationId): `com.woojin.sharedcalendar`

---

## 2. Android Studio 설치 → 프로젝트 열기

1. https://developer.android.com/studio 에서 Android Studio를 내려받아 설치합니다. (설치 마법사에서 기본 Android SDK를 함께 설치합니다.)
2. 이 zip 파일을 풀고, Android Studio에서 **File > Open...** 으로 `shared-calendar-sync` 폴더를 엽니다.
3. 처음 열면 Gradle 동기화가 자동으로 시작되며 필요한 라이브러리를 인터넷에서 내려받습니다. (몇 분 걸릴 수 있습니다.)
4. 상단에 **"Gradle sync failed"** 가 뜨면 화면의 오류 메시지를 확인합니다. 인터넷 연결 문제가 아니라면 **File > Sync Project with Gradle Files** 를 다시 실행해 보세요. (`google-services.json` 누락은 동기화가 아니라 빌드 단계에서 `File google-services.json is missing` 오류로 나타납니다. 아래 3단계의 파일을 먼저 넣어 두면 됩니다.)

---

## 3. Firebase 콘솔 설정 (앱당 한 번만)

### 3-1. Firebase 프로젝트 만들기
1. https://console.firebase.google.com 에 로그인하고 **프로젝트 추가**를 누릅니다.
2. 프로젝트 이름을 정합니다(예: `shared-calendar-sync`). Google Analytics는 꺼도 됩니다.
3. 프로젝트가 만들어지면 왼쪽 메뉴의 **Build > Authentication** 으로 이동합니다.

### 3-2. 로그인 방식(이메일/비밀번호) 켜기
1. **Get started** 를 누릅니다.
2. **Sign-in method** 탭에서 **Email/Password** 를 선택합니다.
3. **Enable** 을 켜고 **Save** 를 누릅니다. (다른 로그인 방식은 필요 없습니다.)

### 3-3. Firestore 데이터베이스 만들기
1. 왼쪽 메뉴의 **Build > Firestore Database** 로 이동합니다.
2. **Create database** 를 누릅니다.
3. 위치(Location)는 가까운 곳(예: `asia-northeast3` 서울)을 고르고, **Start in production mode**(프로덕션 모드)를 선택해 만듭니다.
4. 데이터베이스가 만들어지면 **Rules** 탭을 엽니다.

### 3-4. 보안 규칙 게시
1. 이 프로젝트의 `firebase/firestore.rules` 파일 내용을 **전부 복사**해 Firestore **Rules** 탭의 편집 영역에 붙여넣습니다.
2. **Publish** 를 눌러 게시합니다.
3. 규칙 요약:
   - `invites/{code}`: 로그인한 사용자만 조회, 만든 사람만 삭제
   - `groups/{groupId}`: 멤버만 읽기 / 생성은 로그인한 사용자 본인(초대코드 문서가 먼저 있어야 함) / 수정은 "초대코드가 맞는 본인 추가" 또는 "본인 제거"만
   - `groups/{groupId}/events/{docId}`: 멤버만 읽기 / 만들기·수정·삭제는 멤버이면서 작성자 본인(`ownerUid == request.auth.uid`)만
   - `groups/{groupId}/memories/{docId}`: 멤버만 읽기 / 만들기·수정·삭제는 멤버이면서 작성자 본인(`authorUid == request.auth.uid`)만 / 메모 500자, 사진 base64 650,000자 이하
   - ⚠️ 일정 문서에 `calendarId`, `calendarColor`(캘린더 기본 색상), `isHoliday`(공휴일 여부) 필드가 추가됐고, 추억 메모용 `memories` 컬렉션이 새로 생겼습니다. 이미 규칙을 게시한 경우 **새 `firestore.rules` 내용을 다시 게시**해야 동기화와 추억 메모가 거부되지 않습니다.

### 3-5. 안드로이드 앱 등록 + `google-services.json` 받기
1. Firebase 콘솔 왼쪽 위 **프로젝트 설정(톱니바퀴) > 프로젝트 설정** → **Your apps** 탭 → **Android** 아이콘(안드로이드 로봇)을 누릅니다.
2. **Android 패키지 이름**에 정확히 `com.woojin.sharedcalendar` 를 입력합니다. (다르면 빌드 후 앱이 Firebase에 연결되지 않습니다.)
3. 앱 닉네임(선택)을 입력하고 **앱 등록**을 누릅니다.
4. **google-services.json 다운로드** 를 눌러 파일을 내려받습니다.
5. 이 파일을 프로젝트의 **`shared-calendar-sync/app/google-services.json`** 위치에 그대로 넣습니다. (폴더 이름이 `app` 입니다. `app/src` 안이 아닙니다!)
6. 이제 Android Studio에서 **File > Sync Project with Gradle Files** 를 실행합니다.

> SDK SHA-1/디버그 서명은 이 앱에서 쓰지 않습니다(이메일/비밀번호 로그인만 사용). 패키지 이름만 `com.woojin.sharedcalendar` 로 정확히 등록하면 됩니다.

---

## 4. APK 빌드하기

1. Android Studio 상단 메뉴에서 **Build > Build Bundle(s) / APK(s) > Build APK(s)** 를 선택합니다.
2. 아래 알림에 **"APK(s) generated successfully"** 가 뜨면 **locate** 를 눌러 파일을 찾습니다.
   - 경로: `shared-calendar-sync/app/build/outputs/apk/debug/app-debug.apk`
3. 이 `app-debug.apk` 파일을 카카오톡/드라이브/이메일 등으로 지인에게 보내면 설치할 수 있습니다.
   - 폰에서 APK를 열면 "출처를 알 수 없는 앱 설치"를 허용해야 할 수 있습니다.
   - Play 스토어에 올리지 않고 지인끼리만 쓰는 용도라면 debug APK로 충분합니다.

> 빌드가 실패하며 `File google-services.json is missing` 이 보이면 3-5단계의 파일 위치(`app/google-services.json`)를 확인하세요.

---

## 5. 앱 사용 흐름 (지인에게 안내할 내용)

1. **회원가입**: 이메일·비밀번호(6자 이상)·닉네임을 입력하고 회원가입합니다.
2. **그룹 만들기** (한 명이): 그룹 이름을 입력해 그룹을 만들면 **6자리 초대코드**가 생깁니다. 초대코드는 우측 상단 **설정(⚙) > 초대코드**에서 확인·복사해 지인에게 알려 줍니다.
3. **초대코드로 참여** (나머지): 친구에게 받은 6자리 코드와 닉네임을 입력해 참여합니다.
4. **공유할 캘린더 선택**: 처음 한 번 메인 화면에서 기기 캘린더를 **여러 개** 골라 저장합니다(처음에는 캘린더 읽기 권한을 허용).
   - 저장하면 선택 영역은 메인에서 사라지고, 이후 수정은 우측 상단 **설정(⚙)**에서 합니다. 선택을 모두 해제하고 저장하면 내가 올린 일정이 서버에서 정리됩니다.
5. **동기화**: 메인에는 마지막 동기화 시각과 **성공/실패 상태**(실패 시 이유와 **재시도** 버튼)만 보입니다. **'지금 바로 동기화' 버튼과 자동 동기화 스위치는 설정 > 자동 동기화**에 있습니다. 자동 동기화를 켜면 캘린더가 바뀔 때 즉시, 그리고 15분마다 백업 동기화됩니다.
6. **공유 캘린더 일정**: 멤버 전원의 일정이 **월간 캘린더** 형태로 보입니다(오늘 날짜가 기본, 일요일 빨강/토요일 파랑, 오늘은 초록 표시). **좌우 스와이프**나 화살표로 월을 이동하고, **오늘** 버튼으로 오늘 달로 돌아옵니다.
   - 날짜 상세는 처음에는 숨겨져 있고 **날짜를 눌렀을 때만** 아래에 시간순(종일 일정 먼저)으로 나타납니다. 같은 날짜를 다시 누르거나 닫기를 누르면 숨겨집니다.
   - **여러 날 일정**(예: 12/20~21)은 날짜 셀마다 끊기지 않고 **연속 바**로 이어져 표시됩니다.
   - 일정이 많은 날은 **'+n개'**로 표시되며, 누르면 그날 전체 목록이 열립니다.
   - 상단 **멤버 범례**를 누르면 특정 멤버 일정만 켜고 끌 수 있고, 숨긴 멤버는 이 기기에만 저장됩니다.
   - **일정 검색**에서 제목으로 찾으면 결과를 눌러 해당 날짜로 바로 이동합니다.
   - **멤버별 색상**은 설정에서 멤버마다 고를 수 있고, 이 기기에만 저장됩니다. 고르지 않으면 각 캘린더의 **기본 색상**을 쓰고, 그것도 없으면 기본 지정 색상을 씁니다.
   - **공휴일 캘린더**(예: 대한민국의 휴일) 일정은 일정 바/목록으로 추가되지 않고 **날짜 칸 자체에 빨간색 음영**으로 표시됩니다. 날짜를 누르면 상세 위에 공휴일 이름만 표시됩니다.
   - **추억 앨범**: 날짜 상세 아래 **추억 > 메모 추가**에서 사진·짧은 메모를 남기면 멤버 전원이 볼 수 있습니다. 메모 있는 날짜는 주황 점으로 표시되고, 내 메모는 수정/삭제할 수 있습니다.
7. **공유 해제 (내 일정 삭제)**: 그룹에는 남되 내가 공유한 일정만 서버에서 모두 지우고 캘린더 선택을 해제합니다. 나중에 다시 캘린더를 고르면 다시 공유됩니다.
8. **그룹 나가기 (내 일정 삭제)**: 그룹에서 나가면 내가 올린 일정과 추억 메모가 서버에서 모두 삭제되고 자동 동기화가 꺼집니다.

---

## 6. 프로젝트 구조

```
shared-calendar-sync/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradlew / gradlew.bat / gradle/wrapper/...
├── firebase/
│   └── firestore.rules                ← Firestore Rules 탭에 붙여넣을 보안 규칙
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml        ← READ_CALENDAR, INTERNET 권한
│       ├── res/values/strings.xml, themes.xml, colors.xml
│       ├── res/mipmap-anydpi-v26/ic_launcher.xml, res/drawable/ic_launcher_foreground.xml
│       └── java/com/woojin/sharedcalendar/
│           ├── MainActivity.kt          ← Firestore 오프라인 캐시(영구 캐시) 활성화
│           ├── data/
│           │   ├── CalendarReader.kt      ← 기기 캘린더 목록 / 선택한 캘린더들의 최근 1년~앞으로 1년 일정(Instances) 조회
│           │   ├── GroupRepository.kt     ← Auth 로그인·회원가입, 그룹 생성/참여/나가기, 실시간 구독
│           │   └── AppPreferences.kt      ← 선택한 캘린더들/그룹, 자동 동기화, 멤버별 색상/숨김, 마지막 동기화 결과 저장
│           ├── sync/
│           │   ├── CalendarSyncWorker.kt  ← CoroutineWorker: upsert + 로컬에서 삭제된 일정 정리
│           │   └── SyncScheduler.kt       ← content URI 트리거 + 15분 주기 백업 예약
│           └── ui/
│               ├── MainScreen.kt          ← 로그인/그룹/월간 캘린더/설정 Compose 화면
│               ├── MainViewModel.kt       ← 화면 상태와 동작
│               └── theme/Theme.kt
└── README.md
```

### Firestore 데이터 구조

```
invites/{code}                      { groupId, createdBy, createdAt }
groups/{groupId}                    { name, inviteCode, ownerUid, members:[uid,...], memberNames:{uid:닉네임}, createdAt }
groups/{groupId}/events/{uid}_{calendarId}_{eventId}_{startMillis}
                                    { ownerUid, ownerName, calendarId, eventId, title, startMillis, endMillis, allDay, updatedAt }
groups/{groupId}/memories/{docId}   { date(yyyy-MM-dd), text, photoBase64?, authorUid, authorName, createdAt, updatedAt }
```

- 일정 문서 ID가 `{내 uid}_{calendarId}_{eventId}_{startMillis}` 이므로 멤버마다 자기 문서만 만들고 고칠 수 있고, 반복 일정 회차끼리 겹치지 않습니다.
- 동기화할 때 서버에 있는 "내가 올린 문서"와 기기의 현재 일정(최근 1년~앞으로 1년)을 비교해, 기기에서 지워졌거나 선택 해제한 캘린더의 일정, 조회 범위를 벗어난 일정은 서버에서도 삭제합니다.
- 구버전에서 단일 캘린더를 골라 둔 경우, 업데이트 후 그 선택이 다중 선택으로 자동 이전되고 메인 선택 영역은 다시 나타나지 않습니다.

---

## 7. 문제 해결

| 증상 | 확인할 것 |
|---|---|
| Gradle 동기화 실패: `File google-services.json is missing` | `app/google-services.json` 위치 확인 (3-5단계) |
| 빌드 후 앱 실행 시 `Default FirebaseApp is not initialized` | `google-services.json`의 패키지 이름이 `com.woojin.sharedcalendar` 인지 확인 후 다시 빌드 |
| 로그인은 되는데 일정이 안 보임 / `PERMISSION_DENIED` | Firestore **Rules** 탭에 `firebase/firestore.rules` 내용을 게시했는지 확인 |
| 친구가 초대코드로 참여 못 함 | 코드 6자리 대문자 확인, 그룹을 만든 사람이 초대코드를 만들어 둔 상태인지 확인 |
| 캘린더 목록이 비어 있음 | '캘린더 읽기 권한 허용'을 눌렀는지, 폰의 캘린더 앱에 캘린더가 하나 이상 있는지 확인 |
| 자동 동기화가 늦어짐 | 배터리 절약 모드/제조사 최적화로 백그라운드가 제한될 수 있습니다. 폰 설정에서 이 앱의 배터리 최적화를 해제하고 앱을 한 번 열어 두면 좋습니다. 15분 주기 백업은 WorkManager 최소 간격입니다. |
| 반복 일정이 안 보임 | 최근 1년~앞으로 1년 범위 안의 회차만 공유됩니다. 범위 밖 회차는 표시되지 않습니다. |

## 8. 비용·운영 참고

- Firebase **Spark(무료) 플랜** 범위에서 소규모 지인 그룹(수 명~수십 명) 사용은 충분합니다.
- Firestore 읽기/쓰기는 그룹 멤버 수 × 일정 수만큼 발생합니다. 일정이 아주 많은 캘린더(수천 개)는 공유용으로 적합하지 않을 수 있습니다.
- 추억 사진은 문서 안에 압축 base64로 저장되므로 사진이 많아지면 앱을 열 때 내려받는 양이 늘어납니다. 소규모 그룹에서 가끔 남기는 용도에 맞춘 설계입니다.
- 이 앱은 공개 배포용이 아니라 지인끼리 쓰는 초기 버전입니다. 앱을 지우거나 로그아웃하면 기기 설정(선택한 캘린더 등)은 초기화되며, 서버에 올라간 일정은 '공유 해제'나 '그룹 나가기'를 눌러야 지워집니다.
