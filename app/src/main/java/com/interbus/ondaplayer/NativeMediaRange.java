package com.interbus.ondaplayer;
final class NativeMediaRange {
  static long[] parse(String header,long length){
    if(header==null||length<0)return null;
    if(!header.matches("bytes=\\d*-\\d*"))return new long[]{-1,-1};
    try{
      String[] parts=header.substring(6).split("-",-1);long first,last;
      if(parts[0].isEmpty()){long count=Long.parseLong(parts[1]);if(count<=0)return new long[]{-1,-1};first=Math.max(0,length-count);last=length-1;}
      else{first=Long.parseLong(parts[0]);last=parts[1].isEmpty()?length-1:Math.min(Long.parseLong(parts[1]),length-1);}
      return first>=0&&first<length&&last>=first?new long[]{first,last}:new long[]{-1,-1};
    }catch(NumberFormatException e){return new long[]{-1,-1};}
  }
}
