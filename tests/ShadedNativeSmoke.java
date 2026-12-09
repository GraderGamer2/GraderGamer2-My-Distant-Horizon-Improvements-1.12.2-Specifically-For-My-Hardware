import java.lang.reflect.Method;
import java.nio.file.*;
import java.sql.*;
import java.util.Arrays;
import java.util.Random;
public class ShadedNativeSmoke {
 public static void main(String[] args) throws Exception {
   String mode=args[0]; Path exchange=Paths.get(args[1]); Files.createDirectories(exchange);
   Class<?> z=Class.forName("dhcomgithubluben.zstd.Zstd");
   Method compress=z.getMethod("compress",byte[].class,int.class), decompress=z.getMethod("decompress",byte[].class,int.class);
   for(int size:new int[]{1,127,4096,65536,1048576}){
     byte[] data=new byte[size];new Random(size).nextBytes(data);
     if(size>1000)Arrays.fill(data,0,size/2,(byte)42);
     byte[] frame=(byte[])compress.invoke(null,data,3);
     if(!Arrays.equals(data,(byte[])decompress.invoke(null,frame,size)))throw new AssertionError("roundtrip "+size);
     Path old=exchange.resolve("baseline-"+size+".zst"), newer=exchange.resolve("native-"+size+".zst");
     if(mode.equals("baseline"))Files.write(old,frame);
     else if(mode.equals("native")){
       if(!Arrays.equals(data,(byte[])decompress.invoke(null,Files.readAllBytes(old),size)))throw new AssertionError("baseline decode");
       Files.write(newer,frame);
     }else if(!Arrays.equals(data,(byte[])decompress.invoke(null,Files.readAllBytes(newer),size)))throw new AssertionError("native decode");
   }
   Class.forName("dh_sqlite.JDBC");
   try(Connection c=DriverManager.getConnection("jdbc:dh_sqlite:"+exchange.resolve("interop.sqlite").toAbsolutePath());Statement s=c.createStatement()){
     try(ResultSet rs=s.executeQuery("PRAGMA integrity_check")){if(!rs.next()||!rs.getString(1).equals("ok"))throw new AssertionError("integrity");}
     if(mode.equals("baseline")){s.execute("CREATE TABLE sample (id INTEGER PRIMARY KEY,payload TEXT)");s.execute("INSERT INTO sample VALUES (1,'baseline')");}
     else{
       try(ResultSet rs=s.executeQuery("SELECT payload FROM sample WHERE id=1")){if(!rs.next()||!rs.getString(1).equals("baseline"))throw new AssertionError("baseline db");}
       if(mode.equals("native"))s.execute("INSERT INTO sample VALUES (2,'native')");
       else try(ResultSet rs=s.executeQuery("SELECT payload FROM sample WHERE id=2")){if(!rs.next()||!rs.getString(1).equals("native"))throw new AssertionError("native db");}
     }
   }
   System.out.println("Shaded JNI and SQLite interop passed: "+mode);
 }
}
