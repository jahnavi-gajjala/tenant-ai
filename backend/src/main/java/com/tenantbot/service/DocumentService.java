package com.tenantbot.service;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
@Service
public class DocumentService {
 private final JdbcTemplate jdbc; private final Chunker chunker; private final AiClient ai;
 public DocumentService(JdbcTemplate jdbc, Chunker chunker, AiClient ai) { this.jdbc=jdbc; this.chunker=chunker; this.ai=ai; }
 public record Result(UUID documentId, String filename, int chunksCreated) {}
 @Transactional
 public Result ingest(UUID tenantId, MultipartFile file) throws IOException {
  // Serialize uploads for a workspace so concurrent requests cannot bypass its file allowance.
  jdbc.queryForObject("SELECT id FROM tenants WHERE id=? AND active=TRUE FOR UPDATE", UUID.class, tenantId);
  String plan = jdbc.queryForObject("SELECT plan FROM tenants WHERE id=?", String.class, tenantId);
  int documentLimit = "PRO".equals(plan) ? 25 : 1;
  Integer currentDocuments = jdbc.queryForObject("SELECT COUNT(*) FROM documents WHERE tenant_id=?", Integer.class, tenantId);
  if (currentDocuments != null && currentDocuments >= documentLimit)
   throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED,
    "Your " + plan + " plan allows " + documentLimit + " document(s). Upgrade your plan or remove a document first.");
  if (file.getSize() > 10L * 1024 * 1024) throw new IllegalArgumentException("File must be 10 MB or smaller");
  if (file.isEmpty()) throw new IllegalArgumentException("File is empty");
  String name = file.getOriginalFilename()==null ? "upload" : file.getOriginalFilename().replace('\\', '/');
  name = name.substring(name.lastIndexOf('/') + 1).trim();
  if (name.isBlank()) name = "upload";
  if (name.length() > 255) name = name.substring(name.length() - 255);
  String type = file.getContentType()==null ? "application/octet-stream" : file.getContentType();
  String text;
  if (name.toLowerCase().endsWith(".pdf") || type.equals("application/pdf")) {
   try (var pdf=Loader.loadPDF(file.getBytes())) { text=new PDFTextStripper().getText(pdf); }
   catch (IOException ex) { throw new IllegalArgumentException("Could not read this PDF. Check that it is not damaged or password-protected."); }
  } else if (name.toLowerCase().endsWith(".txt") && (type.equals("text/plain") || type.equals("application/octet-stream") || type.startsWith("text/"))) {
   text=new String(file.getBytes(), StandardCharsets.UTF_8);
  } else throw new IllegalArgumentException("Only PDF and TXT are supported in this version");
  if (text.length() > 2_000_000) throw new IllegalArgumentException("This document contains too much extracted text (2 MB maximum)");
  List<String> chunks=chunker.split(text,1800,250);
  if (chunks.size() > 200) throw new IllegalArgumentException("This document creates too many chunks. Split it into smaller files.");
  if (chunks.isEmpty()) throw new IllegalArgumentException("No readable text found");
  List<List<Double>> vectors = ai.embedAll(chunks);
  UUID doc=UUID.randomUUID();
  jdbc.update("INSERT INTO documents(id,tenant_id,filename,content_type) VALUES (?,?,?,?)",doc,tenantId,name,type);
  for (int i=0;i<chunks.size();i++) {
   String vector="["+vectors.get(i).stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","))+"]";
   jdbc.update("INSERT INTO document_chunks(id,tenant_id,document_id,chunk_index,content,embedding) VALUES (?,?,?,?,?,?::vector)",
    UUID.randomUUID(),tenantId,doc,i,chunks.get(i),vector);
  }
  return new Result(doc,name,chunks.size());
 }

 @Transactional
 public void delete(UUID tenantId, UUID documentId) {
  int deleted = jdbc.update("DELETE FROM documents WHERE id=? AND tenant_id=?", documentId, tenantId);
  if (deleted == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found in this workspace");
 }
}
