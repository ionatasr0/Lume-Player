package com.interbus.ondaplayer;
import java.util.*;
public final class MusicDiscoveryPlanTest {
  static List<String> original(Collection<String> mounted) {
    Set<String> unique=new HashSet<>(mounted);unique.remove(null);unique.remove("");unique.remove("internal");unique.remove("external");
    List<String> result=new ArrayList<>(unique);
    Collections.sort(result,(a,b)->a.equals(b)?0:a.equals("external_primary")?-1:b.equals("external_primary")?1:a.compareTo(b));
    return result;
  }
  @org.junit.Test(expected=NullPointerException.class) public void nullCollectionStillFails() {
    MusicDiscoveryPlan.volumes(null);
  }
  @org.junit.Test public void originalBoundaries() { main(new String[0]); }
  public static void main(String[] args){
    List<String> mounted=Arrays.asList("7a2b-1f4c","external_primary","internal","external","9b11-2a33","7a2b-1f4c");
    List<String> result=MusicDiscoveryPlan.volumes(mounted);
    if(!result.equals(Arrays.asList("external_primary","7a2b-1f4c","9b11-2a33")))throw new AssertionError(result);
    if(!MusicDiscoveryPlan.volumes(Collections.singletonList("7a2b-1f4c")).equals(Collections.singletonList("7a2b-1f4c")))throw new AssertionError("SD-only device lost its volume");
    if(!MusicDiscoveryPlan.volumes(Collections.emptyList()).isEmpty())throw new AssertionError("Invented primary volume on unmounted storage");
    if(mounted.size()!=6)throw new AssertionError("Input mutated");
    System.out.println("Mounted volume plan passed: internal storage, multiple SD volumes, unmount and no synthetic fallback.");
  }
}
