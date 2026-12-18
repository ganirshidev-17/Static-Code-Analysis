package dev.local.codeinsight.service;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.stmt.CatchClause;
import com.github.javaparser.ast.stmt.IfStmt;
import com.github.javaparser.ast.stmt.ReturnStmt;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.ast.visitor.VoidVisitorAdapter;
import dev.local.codeinsight.model.AnalysisIssue;
import dev.local.codeinsight.model.AnalysisResult;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AnalysisService {
    private final List<AnalysisResult> history = new CopyOnWriteArrayList<>();
    private final JavaParser parser = new JavaParser(new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.BLEEDING_EDGE));

    public AnalysisResult analyze(String project, String file, String code) {
        List<AnalysisIssue> issues = new ArrayList<>();
        String safeProject = blank(project) ? "Untitled project" : project.trim();
        String safeFile = blank(file) ? "Snippet.java" : file.trim();
        String[] lines = code.split("\\R", -1);
        ParseResult<CompilationUnit> parsed = parser.parse(code);
        parsed.getProblems().forEach(problem -> {
            int line = problem.getLocation().flatMap(p -> p.getBegin().getRange()).map(range -> range.begin.line).orElse(1);
            add(issues, "Syntax error", "Critical", line, clean(problem.getMessage()), "Fix the Java syntax at this location, then analyze again.", snippet(lines, line));
        });
        if (parsed.getResult().isPresent()) inspectAst(parsed.getResult().get(), lines, issues);
        inspectLines(lines, issues);
        duplicateLines(lines, issues);
        List<String> passed = new ArrayList<>();
        if (issues.stream().noneMatch(i -> i.rule().equals("Syntax error"))) passed.add("Java syntax parsed successfully");
        if (issues.stream().noneMatch(i -> i.rule().equals("Hardcoded secret"))) passed.add("No obvious hardcoded secrets found");
        if (issues.stream().noneMatch(i -> i.rule().equals("Empty catch block"))) passed.add("No empty catch blocks found");
        int critical = count(issues, "Critical"), high = count(issues, "High"), medium = count(issues, "Medium"), low = count(issues, "Low");
        int score = Math.max(0, 100 - critical * 20 - high * 12 - medium * 6 - low * 2);
        AnalysisResult result = new AnalysisResult(UUID.randomUUID().toString(), safeProject, safeFile, lines.length,
                score, critical, high, medium, low, Instant.now(), List.copyOf(issues), List.copyOf(passed));
        history.add(0, result);
        if (history.size() > 50) history.remove(history.size() - 1);
        return result;
    }

    public List<AnalysisResult> history() { return List.copyOf(history); }
    public Optional<AnalysisResult> find(String id) { return history.stream().filter(r -> r.id().equals(id)).findFirst(); }

    private void inspectAst(CompilationUnit unit, String[] lines, List<AnalysisIssue> out) {
        unit.accept(new VoidVisitorAdapter<Void>() {
            @Override public void visit(VariableDeclarator v, Void arg) {
                super.visit(v, arg);
                String name = v.getNameAsString();
                if (!name.startsWith("_") && !name.equals("serialVersionUID") && !name.equals("log") && occurrences(unit.toString(), name) <= 1)
                    add(out, "Unused variable", "Low", line(v), "'" + name + "' is declared but never referenced.", "Remove it or use it; unused state makes code harder to maintain.", snippet(lines, line(v)));
                if (name.matches("[A-Z].*"))
                    add(out, "Naming convention", "Low", line(v), "Variable '" + name + "' should use lowerCamelCase.", "Rename local variables and fields to start with a lowercase letter.", snippet(lines, line(v)));
            }
            @Override public void visit(CatchClause c, Void arg) {
                super.visit(c, arg);
                if (c.getBody().getStatements().isEmpty()) add(out, "Empty catch block", "High", line(c), "Exception is caught and silently ignored.", "Handle the failure, add context to a logger, or rethrow the exception.", snippet(lines, line(c)));
            }
            @Override public void visit(MethodDeclaration m, Void arg) {
                super.visit(m, arg);
                if (m.getBody().map(b -> b.getStatements().size() > 40).orElse(false)) add(out, "Long method", "Medium", line(m), "Method contains more than 40 top-level statements.", "Split the method into smaller units with clear responsibilities.", snippet(lines, line(m)));
                if (!m.isPrivate() && m.getJavadocComment().isEmpty()) add(out, "Missing documentation", "Low", line(m), "Public or protected method has no Javadoc.", "Add a short Javadoc description, including relevant parameters and return values.", snippet(lines, line(m)));
                if (!m.getNameAsString().matches("[a-z][a-zA-Z0-9]*")) add(out, "Naming convention", "Low", line(m), "Method '" + m.getNameAsString() + "' should use lowerCamelCase.", "Rename methods to lowerCamelCase.", snippet(lines, line(m)));
                m.getBody().ifPresent(body -> {
                    if (maxIfDepth(body) >= 4) add(out, "Deep nesting", "Medium", line(m), "Nested conditions reach four or more levels.", "Use guard clauses or extract nested branches into helper methods.", snippet(lines, line(m)));
                    boolean returned = false;
                    for (Statement st : body.getStatements()) {
                        if (returned && !st.isEmptyStmt()) { add(out, "Unreachable code", "Medium", line(st), "Statement appears after an unconditional return.", "Remove the statement or move it before the return.", snippet(lines, line(st))); break; }
                        if (st instanceof ReturnStmt) returned = true;
                    }
                });
            }
        }, null);
    }

    private void inspectLines(String[] lines, List<AnalysisIssue> out) {
        for (int i = 0; i < lines.length; i++) {
            String s = lines[i]; int n = i + 1;
            if (Pattern.compile("(?i)(password|passwd|secret|api[_-]?key)\\s*=\\s*[\"'][^\"']{4,}[\"']").matcher(s).find())
                add(out, "Hardcoded secret", "Critical", n, "A credential-like value is embedded directly in source code.", "Move secrets to a protected environment variable or secret store and rotate exposed credentials.", s.trim());
            if (s.matches(".*\\.printStackTrace\\s*\\(\\s*\\)\\s*;.*")) add(out, "Unsafe error handling", "Medium", n, "Stack trace is printed directly, which can expose internals and bypass application logging.", "Use a structured logger and avoid returning exception details to users.", s.trim());
            if (s.matches(".*Runtime\\.getRuntime\\s*\\(\\s*\\)\\.exec\\s*\\(.*") || s.matches(".*new\\s+ProcessBuilder\\s*\\(.*")) add(out, "Process execution", "High", n, "External process execution can enable command injection if input is controllable.", "Avoid shell execution; validate arguments strictly and use fixed executable and argument lists.", s.trim());
            if (s.matches(".*Statement\\s+\\w+.*execute(Query|Update)?\\s*\\(.*[+].*")) add(out, "Possible SQL injection", "High", n, "SQL appears to be assembled with string concatenation.", "Use PreparedStatement parameters instead of concatenating input into SQL.", s.trim());
            if (s.trim().length() > 120) add(out, "Long line", "Low", n, "Line exceeds 120 characters.", "Wrap the expression or extract part of it into a named variable.", s.trim());
            if (s.matches("\\s*(//|/\\*).*\\b(TODO|FIXME)\\b.*")) add(out, "Unresolved TODO", "Low", n, "A TODO or FIXME marker remains in the source.", "Resolve the item or track it in your issue system.", s.trim());
        }
    }
    private void duplicateLines(String[] lines, List<AnalysisIssue> out) {
        Map<String,Integer> seen = new HashMap<>();
        for (int i=0;i<lines.length;i++) { String t=lines[i].trim(); if(t.length()<24 || t.startsWith("//") || t.startsWith("*") || t.startsWith("import ")) continue;
            Integer first=seen.putIfAbsent(t,i+1); if(first!=null && i+1-first>2) add(out,"Duplicate code line","Low",i+1,"This statement duplicates line "+first+".","Consider extracting repeated logic into a shared method.",t);
        }
    }
    private int maxIfDepth(Statement s) { int child=0; if(s instanceof IfStmt i) child=1; if(s instanceof BlockStmt b) for(Statement c:b.getStatements()) child=Math.max(child,maxIfDepth(c)); if(s instanceof IfStmt i){child=Math.max(child,i.getThenStmt().isBlockStmt()? maxIfDepth(i.getThenStmt()):maxIfDepth(i.getThenStmt())); if(i.getElseStmt().isPresent()) child=Math.max(child,maxIfDepth(i.getElseStmt().get()));} return child; }
    private int line(com.github.javaparser.ast.Node n) { return n.getBegin().map(p->p.line).orElse(1); }
    private int occurrences(String src,String name) { Matcher m=Pattern.compile("\\b"+Pattern.quote(name)+"\\b").matcher(src); int c=0; while(m.find()) c++; return c; }
    private int count(List<AnalysisIssue> a,String s){return (int)a.stream().filter(i->i.severity().equals(s)).count();}
    private String snippet(String[] lines,int n){return n>0&&n<=lines.length?lines[n-1].trim():"";}
    private String clean(String s){return s.replaceAll("\\s+"," ").trim();}
    private boolean blank(String s){return s==null||s.isBlank();}
    private void add(List<AnalysisIssue> a,String r,String sev,int line,String desc,String rec,String snip){a.add(new AnalysisIssue(r,sev,line,desc,rec,snip));}
}
