package a;

import java.io.ObjectInputStream;
import java.security.MessageDigest;
import java.sql.Statement;

public class Runner {
  public void run(String name) throws Exception {
    Runtime.getRuntime().exec("ls " + name);
  }

  public void find(Statement cursor, String name) throws Exception {
    cursor.execute("SELECT * FROM users WHERE name = '" + name + "'");
  }

  public byte[] digest(byte[] data) throws Exception {
    return MessageDigest.getInstance("MD5").digest(data);
  }

  public Object load(ObjectInputStream stream) throws Exception {
    return stream.readObject();
  }
}
