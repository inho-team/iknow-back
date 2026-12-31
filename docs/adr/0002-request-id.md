# 요청 ID 신뢰

상태 · 기록됨

## 맥락

BFF와 서비스 로그를 연결한다

## 결정

trust-incoming 기본값은 true이며 공개 경계에서는 false로 둔다

## 검토한 대안

모든 요청에서 새 ID 발급

## 결과

추적이 쉽지만 외부 ID 재사용 가능성이 있다

## 되돌리는 비용

2

## 다시 볼 조건

직접 인터넷에 노출할 때

## 검증

RequestIdFilter와 WebMvcStandardsTest
