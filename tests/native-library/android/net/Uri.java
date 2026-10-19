package android.net;
public final class Uri{
 private final String value;private Uri(String s){value=s;}
 public static Uri parse(String s){return new Uri(s);}
 public String getAuthority(){return java.net.URI.create(value).getAuthority();}
 public String getLastPathSegment(){String p=java.net.URI.create(value).getRawPath();return decode(p.substring(p.lastIndexOf('/')+1));}
 public static String encode(String s){try{return java.net.URLEncoder.encode(s,"UTF-8");}catch(Exception e){throw new RuntimeException(e);}}
 public static String decode(String s){try{return java.net.URLDecoder.decode(s,"UTF-8");}catch(Exception e){throw new RuntimeException(e);}}
 public String toString(){return value;}
 public boolean equals(Object o){return o instanceof Uri&&value.equals(((Uri)o).value);}
 public int hashCode(){return value.hashCode();}
}
