package example.report;

public record ReportResponse(String noteId, String title, long revision, String generatedAt) {}
