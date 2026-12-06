package by.bsuir.kinopotok.auth;
import com.fasterxml.jackson.databind.ObjectMapper;import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;import java.time.Instant;import java.util.*;
public record SessionRecord(String sessionId,UUID userId,String email,String displayName,List<String> roles,Instant expiresAt){
 private static final ObjectMapper JSON=new ObjectMapper().registerModule(new JavaTimeModule());
 public SessionRecord{if(sessionId==null||sessionId.isBlank()||userId==null||email==null||!email.contains("@")||expiresAt==null)throw new IllegalArgumentException("Некорректная сессия");roles=List.copyOf(roles);if(roles.stream().anyMatch(r->!Set.of("CLIENT","EMPLOYEE","ADMIN").contains(r)))throw new IllegalArgumentException("Некорректная роль в сессии");}
 public String encode(){try{return JSON.writeValueAsString(this);}catch(Exception e){throw new IllegalStateException("Не удалось сериализовать сессию",e);}}
 public static SessionRecord decode(String value){try{SessionRecord record=JSON.readValue(value,SessionRecord.class);if(record.expiresAt().isBefore(Instant.now()))throw new IllegalArgumentException("Сессия истекла");return record;}catch(Exception e){throw new IllegalArgumentException("Повреждённая Redis-сессия",e);}}
}
