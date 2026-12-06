package by.bsuir.kinopotok.security;
import by.bsuir.kinopotok.contracts.AuthenticationRequiredException;import by.bsuir.kinopotok.contracts.model.PrincipalView;import org.springframework.security.core.*;import org.springframework.security.core.context.SecurityContextHolder;import org.springframework.stereotype.Component;import java.util.*;
@Component public class AuthenticationFacade{
 public PrincipalView current(){Authentication a=SecurityContextHolder.getContext().getAuthentication();if(a==null||!a.isAuthenticated()||"anonymousUser".equals(a.getPrincipal()))throw new AuthenticationRequiredException("Требуется аутентификация");if(a.getDetails() instanceof PrincipalView p)return p;UUID id;try{id=UUID.fromString(a.getName());}catch(Exception e){throw new AuthenticationRequiredException("Некорректный пользовательский контекст");}List<String> roles=a.getAuthorities().stream().map(GrantedAuthority::getAuthority).map(r->r.startsWith("ROLE_")?r.substring(5):r).toList();return new PrincipalView(id,"mock@local","Mock User",roles,null);}
 public UUID currentUserId(){return current().id();}
 public void clear(){SecurityContextHolder.clearContext();}
}
