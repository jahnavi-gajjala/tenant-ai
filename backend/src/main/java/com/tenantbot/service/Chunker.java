package com.tenantbot.service;
import org.springframework.stereotype.Component;
import java.util.*;
@Component
public class Chunker {
 public List<String> split(String input, int size, int overlap) {
  if (size < 1) throw new IllegalArgumentException("Chunk size must be positive");
  if (overlap < 0 || overlap >= size) throw new IllegalArgumentException("Chunk overlap must be non-negative and smaller than chunk size");
  String text = input == null ? "" : input.replaceAll("\\s+", " ").trim();
  List<String> out = new ArrayList<>();
  int start = 0;
  while (start < text.length()) {
   int end = Math.min(start + size, text.length());
   if (end < text.length()) { int boundary = text.lastIndexOf(' ', end); if (boundary > start + size/2) end = boundary; }
   out.add(text.substring(start, end).trim());
   if (end >= text.length()) break;
   int next = Math.max(start + 1, end - overlap);
   if (next < text.length() && text.charAt(next - 1) != ' ') {
    int wordStart = text.lastIndexOf(' ', next) + 1; // back up to the start of the word
    if (wordStart > start) next = wordStart;
   }
   start = next;
  }
  return out;
 }
}
