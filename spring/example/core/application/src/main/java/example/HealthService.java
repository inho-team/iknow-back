package example;

import example.domain.ServiceHealth;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.stereotype.Service;

/** 생존 확인은 DB를 호출하지 않으며 종료가 시작되면 준비 확인도 DB를 호출하지 않는다. */
@Service
record HealthService(ApplicationAvailability availability, ReadinessProbe database) {
    ServiceHealth health() {
        return ServiceHealth.ok();
    }

    boolean ready() {
        return availability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC && database.ready();
    }
}
