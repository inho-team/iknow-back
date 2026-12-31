package example;

/** 저장소가 없는 구성도 지원하는 준비 상태 확인 포트. */
interface ReadinessProbe {
    boolean ready();
}
