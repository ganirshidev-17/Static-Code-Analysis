package dev.local.codeinsight.controller;

import dev.local.codeinsight.model.AnalyzeRequest;
import dev.local.codeinsight.model.AnalysisResult;
import dev.local.codeinsight.service.AnalysisService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api")
public class AnalysisController {
    private final AnalysisService service;
    public AnalysisController(AnalysisService service){this.service=service;}
    @PostMapping("/analyze") public AnalysisResult analyze(@RequestBody AnalyzeRequest r){
        if(r==null||r.code()==null||r.code().isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Paste Java source code to analyze.");
        if(r.code().length()>1_000_000) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Source code exceeds the 1 MB limit.");
        if(r.fileName()!=null&&!r.fileName().toLowerCase(Locale.ROOT).endsWith(".java")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Only .java source files are supported.");
        return service.analyze(r.projectName(),r.fileName(),r.code());
    }
    @PostMapping(value="/upload", consumes=MediaType.MULTIPART_FORM_DATA_VALUE) public AnalysisResult upload(@RequestPart("file") MultipartFile file,@RequestParam(defaultValue="Untitled project") String projectName){
        if(file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"The uploaded file is empty.");
        String originalName=file.getOriginalFilename();
        if(originalName==null||!originalName.toLowerCase(Locale.ROOT).endsWith(".java")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Only .java source files are supported.");
        if(file.getSize()>1_000_000) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Source file exceeds the 1 MB limit.");
        try{return service.analyze(projectName,originalName,new String(file.getBytes(), StandardCharsets.UTF_8));}
        catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Could not read uploaded file.");}
    }
    @GetMapping("/history") public List<AnalysisResult> history(){return service.history();}
    @GetMapping(value="/report/{id}.csv",produces="text/csv") public ResponseEntity<byte[]> report(@PathVariable String id){
        AnalysisResult r=service.find(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Analysis not found."));
        StringBuilder b=new StringBuilder("Project,File,Analyzed at,Score,Total issues,Critical,High,Medium,Low,Severity,Issue,Line,Description,Recommendation,Snippet\r\n");
        if(r.issues().isEmpty()) b.append(csv(r.projectName())).append(',').append(csv(r.fileName())).append(',').append(csv(r.analyzedAt().toString())).append(',').append(r.score()).append(",0,0,0,0,0,,,,,,\r\n");
        for(var i:r.issues()) b.append(csv(r.projectName())).append(',').append(csv(r.fileName())).append(',').append(csv(r.analyzedAt().toString())).append(',').append(r.score()).append(',').append(r.issues().size()).append(',').append(r.critical()).append(',').append(r.high()).append(',').append(r.medium()).append(',').append(r.low()).append(',').append(csv(i.severity())).append(',').append(csv(i.rule())).append(',').append(i.line()).append(',').append(csv(i.description())).append(',').append(csv(i.recommendation())).append(',').append(csv(i.snippet())).append("\r\n");
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=code-insight-"+id.substring(0,8)+".csv").contentType(new MediaType("text","csv",StandardCharsets.UTF_8)).body(b.toString().getBytes(StandardCharsets.UTF_8));
    }
    private String csv(String s){return "\""+s.replace("\"","\"\"")+"\"";}
}
