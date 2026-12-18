package dev.local.codeinsight.model;

import java.time.Instant;
import java.util.List;

public record AnalysisResult(String id, String projectName, String fileName, int lines, int score,
                             int critical, int high, int medium, int low, Instant analyzedAt,
                             List<AnalysisIssue> issues, List<String> passedChecks) {}
