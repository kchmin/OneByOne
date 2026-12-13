---
paths:
  - "backend/**"
---
# 백엔드 규칙 (Spring Boot)

`affaan-m/ECC`(MIT)의 Java·Spring Boot 규칙에서 이 프로젝트에 맞는 것만 추려 고쳐 쓴 것이다.

## 구조

- 패키지는 기능별로 나눈다: `task`, `event`, `memo`, `scrum`, `meeting`, `ai`, `stt`, `mail`, `report`, `rag`, `order`, `search`, `attachment`, `config`, `common`.
- 기능 안에서 계층을 나눈다: Controller(요청·응답만) → Service(업무 규칙) → Repository(DB).
- Controller와 Repository에는 업무 규칙을 두지 않는다.

## 코드

- 의존성은 생성자로 받는다. 필드 주입(`@Autowired` 필드)은 쓰지 않는다.
- 요청·응답 객체는 `record`로 만든다. 엔티티를 응답으로 그대로 내보내지 않는다.
- 필드는 기본적으로 `final`로 둔다.
- 찾지 못할 수 있는 조회는 `Optional`을 돌려준다. `Optional`을 필드나 매개변수로 쓰지 않는다.
- 업무 오류는 `RuntimeException`을 상속한 전용 예외로 던지고, 메시지에 대상 ID 같은 맥락을 넣는다.
- `catch (Exception e)`는 맨 바깥 처리기에서만 쓴다.

## API

- 주소와 응답 필드 이름은 기존 `Api` 인터페이스(`win/src/shared/types.ts`)의 타입과 맞춘다. 화면 코드를 그대로 옮길 수 있어야 한다.
- 응답 필드는 camelCase로 내보낸다 (DB 열은 snake_case).
- 날짜와 시각의 형식은 기존 타입을 따른다: 날짜 `YYYY-MM-DD`, 시각 `HH:MM`, 일시는 ISO 문자열.
- 오류 응답 형식은 하나로 통일하고(#2에서 정함), 공통 예외 처리기에서 만든다.
- 입력은 Controller 경계에서 검증한다 (Bean Validation).

## 보안

- 비밀 값은 환경 변수로 받는다. 코드와 설정 파일에 적지 않는다.
- SQL에 입력값을 이어 붙이지 않는다. 항상 매개변수로 넘긴다.
- 오류 응답에 스택 추적, 내부 경로, SQL 오류를 넣지 않는다. 자세한 내용은 서버 로그에만 남긴다.
- 비밀번호, 토큰, API 키를 로그에 남기지 않는다.
- 올린 파일은 이름과 경로를 검증한다. 받은 파일 이름으로 서버 경로를 만들지 않는다.

## 테스트

- JUnit 5, AssertJ, Mockito를 쓴다.
- Service의 업무 규칙은 단위 테스트로 확인한다.
- Repository와 PostgreSQL 전용 타입 매핑은 실제 PostgreSQL로 확인한다. H2 같은 다른 DB로 대신하지 않는다.
- 테스트는 기존 DB의 실제 데이터를 바꾸지 않는다. 테스트용 DB를 따로 쓴다.
- 테스트 이름: `메서드_상황_기대결과`. `@DisplayName`에 한글 설명을 적는다.
