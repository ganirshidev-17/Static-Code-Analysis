# CodeSight — Local Java Static Analysis

CodeSight is a self-contained Spring Boot application for reviewing Java source without executing it. JavaParser checks syntax and supplies source locations; the local rule engine checks for common security, correctness, naming, and maintainability problems. It uses no external analysis service or API.

## Requirements

- JDK 17 or newer
- Maven 3.6 or newer

## Run

From the project directory:

```sh
mvn spring-boot:run
```

Open [http://localhost:8080](http://localhost:8080). Paste Java source or upload a `.java` file, then select **Analyze code**. The source is parsed only; the application never compiles or executes uploaded code.

## Features

- Syntax diagnostics from JavaParser, plus checks for unused variables, empty catch blocks, unreachable statements, repeated lines, long methods and lines, nested conditions, missing Javadoc, naming, TODO markers, embedded secrets, process execution, and likely SQL concatenation.
- Severity, source line, description, snippet, and recommendation for each finding.
- Quality score and severity counts based on the actual result.
- Search and severity filters, recent analysis history, and downloadable CSV report.
- REST API: `POST /api/analyze` (JSON), `POST /api/upload` (multipart), `GET /api/history`, and `GET /api/report/{id}.csv`.

History is held in memory and is cleared when the server restarts. The rule engine is intentionally heuristic; a clean result means the implemented checks found no issue, not that the source is formally proven safe.
