package dev.local.codeinsight.model;

public record AnalysisIssue(String rule, String severity, int line, String description, String recommendation, String snippet) {}
