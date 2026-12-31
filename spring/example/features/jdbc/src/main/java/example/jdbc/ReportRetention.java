package example.jdbc;

import java.time.OffsetDateTime;

public interface ReportRetention {
    int deleteCompletedBefore(OffsetDateTime cutoff);
}
