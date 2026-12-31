package a

import java.io.ObjectInputStream
import java.security.MessageDigest
import java.sql.Statement

class Runner {
  fun run(name: String) {
    Runtime.getRuntime().exec("ls " + name)
  }

  fun find(cursor: Statement, name: String) {
    cursor.execute("SELECT * FROM users WHERE name = '" + name + "'")
  }

  fun digest(data: ByteArray): ByteArray {
    return MessageDigest.getInstance("MD5").digest(data)
  }

  fun load(stream: ObjectInputStream): Any {
    return stream.readObject()
  }
}
