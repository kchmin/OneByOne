# OneByOne

기존 Electron 앱 WorkLog(업무관리: 할 일, 일정, 메모, 스크럼, 회의 녹음과 회의록, AI 도구)를 React + Spring Boot 웹 앱으로 다시 만드는 프로젝트.

- GitHub: `kchmin/OneByOne` (공개 저장소)
- 기존 앱 소스: `C:\00_WORK\99_ONEBYONE\win` (읽기만 한다. 고치지 않는다.)

## 일하는 순서

1. 작업은 GitHub 이슈 단위로 한다. 마일스톤 1번부터 차례로 진행한다.
2. 이슈에 없는 기능은 먼저 이슈로 등록한 뒤 구현한다.
3. `유형:결정필요` 이슈는 사용자의 결정 없이 구현하지 않는다.
4. 이슈 하나를 끝내면 `main`에 커밋하고 바로 푸시한다. 제목 끝에 `(#번호)`, 본문에 `Closes #번호`를 적는다. 혼자 진행하는 동안에는 브랜치와 PR을 만들지 않는다.
5. 이슈를 끝낼 때 `docs/wiki/작업-기록.md`에 한 일과 정한 것을 적는다. 문서의 원본은 `docs/wiki/`이고 GitHub Wiki에 반영한다.
6. 커밋은 저장소에 설정된 GitHub noreply 주소로 한다. 푸시는 `secret.txt`의 토큰을 명령에만 넘겨서 하고, 원격 주소나 git 설정에 토큰을 저장하지 않는다.

## 결정된 사항

- **로그인 없음** (#7, 2026-12-13 사용자 결정): 기존 앱처럼 혼자 쓰는 앱이다. 사용자 구분, 권한, 로그인 화면을 만들지 않는다. 대신 서버는 이 PC(127.0.0.1)에서만 접속된다.
- **기능은 기존 소스 그대로** (2026-12-13 사용자 결정): 동작, 항목, 문구는 기존 앱(`win/src`)을 따른다. 웹이라서 그대로 할 수 없는 것만 바꾸고, 바꾼 것은 작업 기록에 적는다.
- **DB**: 새로 만들지 않고 기존 앱의 PostgreSQL DB를 그대로 쓴다. 규칙은 `.claude/rules/database.md`.
- **디자인**: 기준은 루트의 `DESIGN.md`이고, 아래쪽 "OneByOne 적용" 절이 이 프로젝트의 규칙이다 (#40). shadcn/ui + Tailwind CSS 4, 글꼴은 Pretendard. 테마 값은 `frontend/src/index.css`. 화면을 만들거나 고치면 `/design`과 해당 화면을 어두운·밝은 테마로 띄워 확인한다. 기존 앱의 `styles.css`는 옮기지 않는다.
- **백엔드**: Spring Boot 4.2, Java 21, Gradle (#2). 패키지는 `io.github.kchmin.onebyone` 아래에 기능별로 나눈다. 오류 응답은 `ApiError`(`code`, `message`, `fields`) 한 가지 형식이다.
- **프론트엔드**: React 19, TypeScript, Vite, React Router (#3). 서버 호출은 `src/api`의 `api` 객체로만 한다. `@/`는 `src/`를 가리킨다.
- **화면 틀** (#5): 메뉴와 주소는 `frontend/src/app/menu.ts`. 화면을 만들면 `src/App.tsx`에서 그 메뉴의 `PlaceholderPage`를 실제 화면으로 바꾸고 `menu.ts`의 이슈 번호를 지운다. shadcn/ui의 `CommandDialog`는 안쪽을 `Command`로 감싸야 한다.
- **실시간 이벤트** (#6): SSE. 서버는 `EventHub.publish(이름, 내용)`, 화면은 `subscribe(이름, 함수)`(`frontend/src/api/events.ts`). 이벤트 이름은 기존 앱의 `onXxx` 이름을 따른다. 서버의 `ping` 주기(10초)와 화면의 기다림(25초)은 함께 바꾼다.
- **설정** (#8): 서버의 `데이터 폴더/config.json`에 저장한다(`ONEBYONE_DATA_DIR`, 기본은 사용자 홈의 `.onebyone`). DB 접속 정보는 환경 변수가 없으면 기존 앱의 설정 파일에서 읽는다. DB 비밀번호와 API 키는 화면으로 보내지 않는다. 서버를 띄워 확인할 때는 `ONEBYONE_DATA_DIR`을 임시 폴더로 줘서 실제 설정을 바꾸지 않는다.
- **테스트용 DB** (#9, 사용자 승인): 같은 서버의 `worklog_test`. `node scripts/make-test-db.mjs`로 만든다(기존 DB의 구조만 복사). 쓰기 테스트는 `TestDatabase`를 쓰는 `@SpringBootTest`로 만들고 `@Transactional`로 되돌린다. 쓰기가 있는 화면을 브라우저로 확인할 때는 서버에 `ONEBYONE_DB_URL=jdbc:postgresql://localhost:5432/worklog_test`를 준다. 기존 DB(`worklog`)에는 쓰지 않는다.
- **일부 수정 요청**: `PATCH`는 본문을 `JsonNode`로 받아 `common/Patch`로 읽는다(보내지 않은 항목은 그대로, null은 비움). 바뀐 뒤에는 Controller에서 `EventHub.publish`로 알린다(트랜잭션이 끝난 뒤).
- **할 일 데이터** (#10): 화면은 `useWork()`(`frontend/src/work/WorkContext.ts`)로 할 일을 읽고 바꾼다. 화면마다 따로 불러오지 않는다. 날짜 함수는 `src/lib/dates.ts`, 중요도 색은 `src/lib/priority.ts`.
- **서식 있는 글** (#10): `components/RichText.tsx`(Tiptap). 저장하는 HTML은 기존 앱이 허용하는 태그만 쓴다(`src/lib/richtext.ts`). 형광펜은 `<mark>`가 아니라 배경색으로 넣는다.
- **화면의 바깥 요소**: 화면 틀이 이미 `<main>`이므로 각 화면의 맨 바깥은 `<div>`로 한다.
- **화면 확인**: 화면을 만들면 빌드만 보지 말고 백엔드와 개발 서버를 띄워 브라우저로 실제 동작과 콘솔 오류를 확인한다. 이 PC에는 `win/node_modules`의 playwright-core와 Edge가 있다.
- **화면 라이브러리**: dnd-kit(칸반), Tiptap(서식 있는 글), lucide는 쓰고 있다. react-markdown(회의록)도 쓰고 있다. Recharts는 쓰는 화면을 만들 때 설치한다. 달력은 기존 앱의 달력을 그대로 옮겼고 FullCalendar는 쓰지 않는다 (#12).
- **달력** (#12, #13): 월간 배치 규칙은 `frontend/src/work/calendar.ts`, 주간·일간은 `work/week.ts`와 `work/WeekView.tsx`. 모양은 `index.css`의 `.cal-*`, `.week-*`. 일정 API의 주소는 `/api/calendar-events`다(`/api/events`는 실시간 이벤트 연결).
- **화면 높이**: 화면 틀이 창 높이에 고정돼 있다. 화면을 꽉 채우는 화면(달력, 칸반)은 맨 바깥에 `h-full`을 주고, 긴 화면은 그냥 두면 안쪽에서 스크롤된다.
- **첨부 파일** (#14): 올린 파일은 `데이터 폴더/attachments/{종류}-{id}/`에 서버가 만든 이름으로 둔다. 기존 앱이 PC 경로로 저장한 첨부는 그 경로의 파일을 읽어 보내고, 지울 때 파일은 건드리지 않는다. 화면은 `components/Attachments.tsx`를 쓴다.
- **할 일 알림** (#15): 서버가 15초마다 확인해 `alerts` 이벤트로 보낸다(`alert` 패키지). 화면은 `app/AlertPanel.tsx`. 테스트에서는 주기 확인을 끈다(`onebyone.remind.enabled=false`).
- **날짜와 시각의 저장**: `hibernate.type.java_time_use_direct_jdbc=true`를 지우지 않는다(지우면 시각 열이 9시간 어긋난다). 기존 앱과 값을 나눠 쓰는 열을 다루는 테스트는 API 왕복만 보지 말고 DB의 값을 SQL로 직접 확인한다.
- **메모판** (#17): 자리 계산은 서버의 `memo/MemoLayout`, 화면은 `pages/MemoPage.tsx`와 `memo/Note.tsx`. 메모지와 할 일이 연결되면 한쪽을 고칠 때 다른 쪽도 바뀌므로 `memosChanged`와 `tasksChanged`를 함께 알린다. 메모지는 어두운 화면에서도 종이 색과 어두운 글자를 쓴다.
- **스크럼** (#18): 계산은 `frontend/src/work/scrum.ts`, 스프린트도 `useWork()`로 읽고 바꾼다. 할 일을 스프린트에 넣고 빼는 것은 할 일 수정(`sprintId`)이다. 번다운 차트는 기존 앱의 SVG를 옮긴 것이라 Recharts를 쓰지 않는다(`work/Burndown.tsx`). 데일리 스크럼(#19)의 계산은 `work/daily.ts`, 기록은 `useScrumLogs()`로 읽는다.
- **전체 검색** (#20): 서버는 `search` 패키지(기존 앱의 SQL 그대로, `JdbcTemplate`), 화면은 `app/SearchPalette.tsx`와 `app/search.ts`. 결과를 고르면 할 일·일정은 화면 틀이 편집 창을 열고, 나머지는 주소로 넘긴다: `/memo?focus=번호`, `/scrum?daily=날짜`, `/meetings/번호`.
- **홈** (#16): 규칙은 `frontend/src/work/home.ts`. 화면 틀의 검색 창은 `useLayout().openSearch`로 연다.
- **회의** (#21): 읽기는 `meeting/MeetingReader`(기존 앱의 SQL, `JdbcTemplate`), 쓰기는 `MeetingService`. 화면은 `pages/MeetingsPage.tsx`(목록)와 `meeting/MeetingDetail.tsx`(상세), 주소는 `/meetings/번호`. 회의 목록은 `useMeetings()`로 읽는다(달력, 홈도 같다). 녹음 파일의 경로는 화면으로 보내지 않고 `/api/meetings/{id}/audio`로 듣는다. 바뀌면 `meetingChanged`에 회의 번호를 담아 알린다. react-markdown은 설치돼 있다.
- **글쓰기 모델** (#22): 글을 쓰는 기능은 모두 `ai/AiService.generate(GenerateRequest)`를 쓴다(쓰는 중인 글은 `onText`, 멈추기는 `Cancel`, 실패는 `AiException`의 메시지를 그대로 보여 준다). Claude는 공식 Java SDK로 부르고, 테스트는 `onebyone.claude.url`로 가짜 서버를 쓴다. 실제 모델을 부르는 테스트는 만들지 않는다.
- **음성 인식** (#23): `stt/SttEngine`이 whisper-server를 직접 띄운다(기존 앱과 같은 방식). 엔진 폴더는 `ONEBYONE_ENGINE_DIR`(기본은 `데이터 폴더/engine`)이고, 이 PC에서 실제 엔진으로 확인할 때는 기존 앱의 `win/engine`을 가리키게 한다(읽기만 한다). 서버를 강제로 끄면 엔진(whisper-server)이 남으므로, 확인이 끝나면 내가 띄운 엔진이 남았는지 보고 그것만 끈다. 상태가 바뀌면 `sttState` 이벤트를 보낸다.
- **녹음** (#24): 화면은 `meeting/recorder.ts`(녹음 상태는 `useSyncExternalStore(subscribeRec, getRecState)`), 서버는 `meeting/RecordingService`. 녹음할 소리와 마이크는 브라우저에 저장한다(`meeting/recordingPrefs.ts`). 브라우저로 확인할 때는 **먼저 설정의 녹음 파일 저장 폴더를 임시 폴더로 바꾼다**(기본값이 기존 앱의 녹음 폴더다). 마이크 대신 소리 파일을 넣으려면 Edge를 `--use-fake-device-for-media-stream --use-fake-ui-for-media-stream --use-file-for-fake-audio-capture=파일.wav`로 띄운다. 받아 적은 문장은 `segment` 이벤트로 온다.
- **녹음 파일 가져오기** (#25): 서버는 `meeting/ImportService`(ffmpeg는 `엔진 폴더/ffmpeg/ffmpeg.exe`), 상태는 `import` 이벤트. 말 구간 자르기는 화면(`meeting/segmenter.ts`)과 서버(`stt/Segmenter`)에 같은 규칙으로 있으므로 한쪽을 바꾸면 다른 쪽도 바꾼다. ffmpeg가 필요한 테스트는 `ONEBYONE_ENGINE_DIR`을 줘야 돈다.
- **회의록** (#26): `meeting/MinutesService`(녹음 중에는 `startLive`, 끝나면 `finish`가 다 쓸 때까지 기다린다). 글 다듬기는 `MinutesText`. 쓰는 중인 글은 `minutes` 이벤트. 회의록을 쓰는 다른 서비스의 테스트에서는 `MinutesService`를 `@MockitoBean`으로 바꾼다(그대로 두면 이 PC의 Ollama를 부를 수 있다).
- **회의 뒤에 하는 일** (#27): `meeting/FollowupService.afterMeeting`이 회의록이 완성된 뒤(녹음 종료, 가져오기 끝)에 설정대로 할 일 등록 등을 한다. 화면에 한 줄로 알릴 것은 `notice` 이벤트(`{message}`)로 보내면 화면 틀이 띄운다.
- **발언자 구분** (#28): `meeting/DiarizeService`가 엔진 폴더의 sherpa-onnx를 돌린다(음성 인식과 같은 방식). 테스트에서는 `setRunner`로 엔진 실행을 바꿔 끼운다. 회의에 딸린 오래 걸리는 작업의 상태는 `meetingJob` 이벤트(`MeetingJobState`)로 알린다.
- **회의 결과 메일** (#29): `meeting/MailService`(초안은 `meetings.followup_mail`), 화면은 `meeting/MailPane.tsx`. 상태는 발언자 구분과 같은 `meetingJob` 이벤트(`job: "mail"`). 새 임시 설정에서는 "회의가 끝나면 자동으로"가 모두 켜져 있으므로, 브라우저 확인 스크립트는 필요 없는 것을 먼저 끈다.
- **글쓰기 화면의 공통** (#30): 모델 상태는 `app/useLlmStatus.ts`와 `app/LlmStatusNote.tsx`로 보여 준다(설정이 바뀌면 서버가 `configChanged`를 보낸다). 여러 개 가운데 하나를 고르는 단추 줄은 `components/Choice.tsx`. 오래 걸리는 글쓰기 요청은 다 쓸 때까지 기다리는 `POST`로 하고, 쓰는 중인 글은 이벤트로, 멈춘 것은 응답의 `cancelled`로 알린다(`mail/MailRewriteService` 참고).
- **업무 보고서** (#31): 읽기와 초안은 `report/ReportService`와 `ReportText`(기존 앱의 SQL과 모양 그대로), 화면은 `pages/ReportPage.tsx`, 기간 계산은 `report/range.ts`. 파일로 저장은 브라우저 내려받기다. 화면에서 서버 자료를 읽는 효과는 `api.xxx().then(...)`을 효과 안에 바로 쓴다(상태를 바꾸는 함수를 효과에서 부르면 린트가 경고한다).
- **문서 Q&A의 문서** (#32): 서버는 `rag/RagDocService`(기존 표 `rag_docs`, `rag_chunks`), 파일에서 글 꺼내기는 `rag/DocText`, 대목 나누기는 `rag/Chunker`(기존 앱과 같은 규칙이므로 바꾸지 않는다). 화면은 `pages/RagPage.tsx`와 `rag/`. 원본 파일의 경로는 화면으로 보내지 않는다. 문서가 바뀌면 `ragDocsChanged`를 보낸다.
- **문서 Q&A의 질문과 답** (#33): 검색은 `rag/RagSearch`(기존 앱과 같은 BM25. 규칙을 바꾸지 않는다), 질문과 답은 `rag/RagChatService`(대화 기록은 `rag_messages`, 근거는 기존 앱과 같은 모양의 JSON), 화면은 `rag/ChatPane.tsx`. 분류 값 `*`는 전체, `@meetings`와 `@memos`는 회의록과 메모다. 쓰는 중인 답은 `ragProgress` 이벤트.
- **실행과 배포** (#38): 쓰는 PC에서 jar 하나를 띄운다(`scripts/build.ps1`, `scripts/start.ps1`, 문서는 `docs/wiki/실행과-배포.md`). 화면은 서버가 함께 내준다(`config/SpaConfig`). 컨테이너와 HTTPS는 쓰지 않는다. `config/LocalOnlyFilter`가 Host와 Origin을 보고 이 PC의 이 앱 화면이 아닌 요청을 거절하므로, 새 화면 주소(개발 서버 포트 등)를 쓰려면 `onebyone.cors.allowed-origins`에 더한다.

## 아직 정하지 않은 사항

정해지면 이 문서에 옮겨 적는다.

- 작업 지시 기능을 서버에서 실행할지 (#34)

## 폴더 구조

```
frontend/   React + TypeScript + Vite
backend/    Spring Boot
docs/wiki/  문서 원본
```

## 기존 앱에서 옮길 때

- 기능의 범위는 기존 소스의 동작을 기준으로 한다. 임의로 기능을 더하거나 빼지 않는다.
- 화면은 `window.api.*`(Electron IPC)를 호출한다. 전체 목록은 `win/src/shared/types.ts`의 `Api` 인터페이스에 있다. 같은 모양의 HTTP 클라이언트를 만들어 화면 코드를 옮긴다.
- 서버에서 화면으로 밀어 주던 이벤트(`onSegment`, `onMinutes` 등)는 #6에서 정한 방식으로 바꾼다.
- PC에 의존하는 기능(파일 경로, 트레이, 전역 단축키, 바탕화면 창, 시스템 소리 녹음)은 그대로 옮길 수 없다. 해당 이슈의 방침을 따른다.

## 비밀 값

- `secret.txt`에는 GitHub 토큰이 들어 있다. 저장소에 올리지 않는다(`.gitignore`에 등록됨). 이슈·PR·커밋·로그에 값을 적지 않는다.
- DB 접속 정보와 API 키는 환경 변수로 받는다. 코드와 설정 파일에 값을 적지 않는다.

## 세부 규칙

- `.claude/rules/backend.md`: Spring Boot 코드
- `.claude/rules/frontend.md`: React 코드
- `.claude/rules/database.md`: 기존 DB 사용 규칙

## 빌드와 실행

- JDK 21이 PATH에 없으면 `JAVA_HOME`을 JDK 21 경로로 주고 Gradle을 돌린다 (이 PC는 사용자 홈의 `.jdks` 아래에 있다).
- 백엔드 테스트: `cd backend && ./gradlew test`. 기존 DB 검증까지 하려면 `ONEBYONE_DB_PASSWORD`를 주고 `./gradlew test --rerun` (환경 변수만 바뀌면 Gradle이 테스트를 다시 돌리지 않는다).
- 기존 DB의 접속 정보는 기존 앱의 설정 파일(`%APPDATA%\WorkLog\config.json`)에 있다. 값을 화면이나 로그에 출력하지 않는다.
- 프론트엔드: `cd frontend && npm run build`, `npm test`, `npm run lint`
- 서버를 띄워 확인했으면 끝난 뒤 반드시 종료한다 (8080, 5173).
