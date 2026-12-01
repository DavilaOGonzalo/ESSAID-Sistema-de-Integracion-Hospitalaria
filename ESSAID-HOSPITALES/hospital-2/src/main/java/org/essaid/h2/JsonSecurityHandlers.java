package org.essaid.h2;
import java.io.IOException; import jakarta.servlet.http.HttpServletRequest; import jakarta.servlet.http.HttpServletResponse; import org.springframework.security.core.AuthenticationException; import org.springframework.security.access.AccessDeniedException; import org.springframework.security.web.AuthenticationEntryPoint; import org.springframework.security.web.access.AccessDeniedHandler;
final class JsonSecurityHandlers {
 private JsonSecurityHandlers() {}
 static AuthenticationEntryPoint unauthorized(){return (request,response,exception)->write(response,401,"No autenticado","Token ausente o inválido");}
 static AccessDeniedHandler forbidden(){return (request,response,exception)->write(response,403,"Prohibido","No cuenta con permisos para esta operación");}
 private static void write(HttpServletResponse response,int status,String error,String message)throws IOException{response.setStatus(status);response.setCharacterEncoding("UTF-8");response.setContentType("application/json");response.getWriter().write("{\"status\":"+status+",\"error\":\""+error+"\",\"message\":\""+message+"\"}");}
}
