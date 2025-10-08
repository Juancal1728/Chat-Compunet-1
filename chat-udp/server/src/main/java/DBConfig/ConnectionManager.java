package DBConfig;

import java.sql.Connection;
import java.sql.DriverManager;

public class ConnectionManager {
   private String url;
   private String user;
   private String password;
   private static ConnectionManager manager;

   public static ConnectionManager getInstance() {
      if (manager == null) {
         manager = new ConnectionManager();
      }
      return manager;
   }

   public static ConnectionManager getInstance(String url, String user, String password) {
      if (manager == null) {
         manager = new ConnectionManager(url, user, password);
      }
      return manager;
   }

   private ConnectionManager(String url, String user, String password) {
      this.url = url;
      this.user = user;
      this.password = password;
   }

   private ConnectionManager() {
      // mismas env vars que usabas en Task Manager
      this.url = System.getenv("url");
      this.user = System.getenv("user");
      this.password = System.getenv("password");

      // fallback si no están seteadas
      if (this.url == null) this.url = System.getenv("DB_URL");
      if (this.user == null) this.user = System.getenv("DB_USER");
      if (this.password == null) this.password = System.getenv("DB_PASS");

      if (this.url == null) this.url = "jdbc:postgresql://127.0.0.1:5432/icesi_chat";
      if (this.user == null) this.user = "chatuser";
      if (this.password == null) this.password = "NuevaClaveSegura123";
   }

   public Connection getConnection() {
      try {
         Class.forName("org.postgresql.Driver");
         return DriverManager.getConnection(this.url, this.user, this.password);
      } catch (Exception e) {
         throw new RuntimeException(e);
      }
   }
}