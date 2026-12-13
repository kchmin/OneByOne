# OneByOne

업무관리 웹 앱. 할 일, 일정, 메모, 스크럼, 회의 녹음과 회의록, AI 도구를 한곳에서 다룬다.
기존 데스크톱 앱(WorkLog, Electron)을 React + Spring Boot로 다시 만드는 프로젝트다.

## 구성

| 폴더 | 내용 |
|---|---|
| `frontend/` | React + TypeScript + Vite |
| `backend/` | Spring Boot (Java 21, Gradle) |
| `docs/wiki/` | 문서. GitHub Wiki에 올리는 원본 |
| `.claude/` | Claude Code 작업 규칙 |

## 필요한 것

- JDK 21
- Node.js 22 이상
- PostgreSQL (기존 WorkLog 앱이 쓰던 DB를 그대로 사용)

## 실행

백엔드 (기본 포트 8080):

```
cd backend
./gradlew bootRun
```

프론트엔드 (기본 포트 5173, `/api` 요청은 백엔드로 넘어간다):

```
cd frontend
npm install
npm run dev
```

개발이 아니라 그냥 쓰려면 jar 하나로 빌드해 띄운다 ([실행과 배포](docs/wiki/실행과-배포.md)):

```
powershell -ExecutionPolicy Bypass -File scripts\build.ps1
powershell -ExecutionPolicy Bypass -File scripts\start.ps1
```

DB 접속 정보는 환경 변수로 준다. 저장소에는 올리지 않는다.

| 환경 변수 | 뜻 | 기본값 |
|---|---|---|
| `ONEBYONE_DB_URL` | JDBC 주소 | `jdbc:postgresql://localhost:5432/worklog` |
| `ONEBYONE_DB_USER` | 사용자 | `postgres` |
| `ONEBYONE_DB_PASSWORD` | 비밀번호 | 없음 |

## 문서

- [문서 첫 화면](docs/wiki/Home.md)
- [개발 환경](docs/wiki/개발-환경.md)
- [실행과 배포](docs/wiki/실행과-배포.md)
- [작업 규칙](docs/wiki/작업-규칙.md)
- [일정](docs/wiki/일정.md)
- [기능 목록](docs/wiki/기능-목록.md)
- [작업 기록](docs/wiki/작업-기록.md)

## 진행 상황

작업은 [이슈](https://github.com/kchmin/OneByOne/issues)와 [마일스톤](https://github.com/kchmin/OneByOne/milestones) 단위로 진행한다.
