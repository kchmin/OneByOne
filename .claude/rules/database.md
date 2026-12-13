---
paths:
  - "backend/**"
---
# DB 규칙: 기존 PostgreSQL을 그대로 쓴다

새 DB나 새 스키마를 만들지 않는다. 기존 앱(WorkLog)이 쓰던 DB에 연결하고, 기존 테이블에 엔티티를 맞춘다.

## 기준

- 스키마의 기준은 `C:\00_WORK\99_ONEBYONE\win\src\main\db.ts`다. 엔티티를 만들 때 이 파일의 `create table`, `alter table` 문을 읽고 열 이름, 타입, 기본값, null 허용 여부를 그대로 맞춘다. 추측으로 매핑하지 않는다.
- 테이블: `people`, `meetings`, `meeting_attendees`, `transcript_segments`, `meeting_speakers`, `tasks`, `events`, `memos`, `sprints`, `scrum_logs`, `work_orders`, `rag_docs`, `rag_chunks`, `rag_messages`, `attachments`, `schema_version`.

## 스키마를 바꾸지 않는다

- `spring.jpa.hibernate.ddl-auto`는 `validate` 또는 `none`만 쓴다. `update`, `create`, `create-drop`은 쓰지 않는다.
- Flyway, Liquibase 같은 마이그레이션 도구를 넣지 않는다. 기존 앱이 `schema_version` 테이블로 스키마 버전을 직접 관리하고 있어서 충돌한다.
- 기존 앱과 같은 DB를 함께 쓰는 동안에는 열 이름과 타입을 바꾸지 않고, 열이나 테이블을 지우지 않는다.
- 스키마를 꼭 바꿔야 하면 구현 전에 사용자에게 확인하고, 방법은 이슈 #37에서 정한 규칙을 따른다.

## 매핑

- `tasks.tags`는 `text[]`, `tasks.checklist`는 `jsonb`다. Hibernate의 배열·JSON 매핑으로 처리하고, 실제 PostgreSQL로 읽고 쓰기를 확인한다.
- 시각 열은 `timestamptz`, `date`, `time`을 구분해 맞춘다.
- 기본 키는 기존 방식(DB가 번호를 매김)을 따른다.
- 기존 데이터가 그대로 읽혀야 한다. 매핑을 만든 뒤 기존 데이터로 조회를 확인한다.

## 조회

- 연관 관계는 기본을 지연 로딩으로 하고, 목록 조회에서 N+1이 생기지 않게 한다.
- 목록 화면용 조회는 필요한 열만 가져온다.
- 읽기 전용 Service 메서드에는 `@Transactional(readOnly = true)`를 붙인다.
- 직접 쓰는 SQL은 매개변수를 쓴다.

## 접속 정보

- 접속 정보는 환경 변수로 받는다. 저장소에 올리지 않는다.
- 기존 DB의 실제 데이터를 바꾸는 작업(삭제, 일괄 수정, 스키마 변경)은 사용자에게 확인한 뒤에 한다.

## 테스트

- `ExistingDatabaseTest`는 기존 DB에 붙어 읽기만 한다. 여기에 데이터를 바꾸는 테스트를 넣지 않는다.
- 추가·수정·삭제를 확인하는 테스트는 테스트용 DB(`worklog_test`)에서 돌린다. 기존 DB를 가리킨 채로 돌리지 않는다. 접속은 `TestDatabase.register`로 하고, `@EnabledIf("io.github.kchmin.onebyone.TestDatabase#available")`와 `@Transactional`을 붙인다.
- 테스트용 DB는 `node scripts/make-test-db.mjs`로 만든다. 기존 DB에서 구조만 복사한다.
- 엔티티를 고치거나 더하면 `ONEBYONE_DB_PASSWORD`를 주고 `./gradlew test --rerun`으로 기존 DB와 맞는지 확인한다.
