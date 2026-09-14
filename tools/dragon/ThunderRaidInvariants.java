import com.bossmystrix.dragon.combat.FairTargetRotation;
import com.bossmystrix.dragon.combat.ThunderStrikeMath;
import java.util.*;

/** Executes production targeting and collision maths, including membership changes and 150 players. */
public final class ThunderRaidInvariants {
    static int checks;
    static void require(boolean condition, String message) { checks++; if(!condition)throw new AssertionError(message); }
    public static void main(String[] args) {
        List<UUID> players = new ArrayList<>();
        for(int i=0;i<150;i++)players.add(new UUID(0,i+1));
        FairTargetRotation<UUID> rotation = new FairTargetRotation<>(id -> id);
        Set<UUID> served = new HashSet<>();
        for(int wave=0;wave<13;wave++) {
            Collections.reverse(players);
            var selected = rotation.take(players,12);
            require(selected.size()==12,"Wave size");
            require(new HashSet<>(selected).size()==12,"Duplicate target in one wave");
            served.addAll(selected);
        }
        require(served.size()==150,"Some participants starved in a complete 150-player cycle");
        require(rotation.take(players,0).isEmpty(),"Zero budget must schedule nothing");
        require(rotation.take(List.of(),12).isEmpty(),"Empty roster");
        require(rotation.take(players,200).size()==150,"Oversized request duplicates players");
        players.removeIf(id -> id.getLeastSignificantBits()%3==0);
        for(int i=151;i<=163;i++)players.add(new UUID(0,i));
        served.clear();
        for(int wave=0;wave<10;wave++) {
            Collections.shuffle(players,new Random(wave));
            var selected=rotation.take(players,12);
            require(players.containsAll(selected),"Departed target selected");
            served.addAll(selected);
        }
        require(served.size()==players.size(),"Membership changes caused starvation");
        require(!ThunderStrikeMath.contains(ThunderStrikeMath.RING,0,0,5.5,0),"Ring's safe centre deals damage");
        require(ThunderStrikeMath.contains(ThunderStrikeMath.RING,4,0,5.5,0),"Ring band misses");
        require(!ThunderStrikeMath.contains(ThunderStrikeMath.RING,6,0,5.5,0),"Ring hits beyond warning");
        require(!ThunderStrikeMath.contains(ThunderStrikeMath.CROSS,3,3,6,0),"Safe quadrant damaged");
        require(ThunderStrikeMath.contains(ThunderStrikeMath.CROSS,5,0,6,0),"Cross arm misses");
        require(!ThunderStrikeMath.contains(ThunderStrikeMath.LINE,0,1.16,6,0),"Line exceeds telegraph width");
        Random rng=new Random(81276);
        for(int i=0;i<20000;i++) {
            int shape=i%4;double yaw=rng.nextDouble()*Math.PI*2;
            double x=rng.nextDouble()*18-9,z=rng.nextDouble()*18-9,r=ThunderStrikeMath.radius(shape);
            double wx=x*Math.cos(yaw)-z*Math.sin(yaw),wz=x*Math.sin(yaw)+z*Math.cos(yaw);
            require(ThunderStrikeMath.contains(shape,x,z,r,0)==ThunderStrikeMath.contains(shape,wx,wz,r,yaw),"Rotation disagrees with footprint");
        }
        rotation.clear();
        long start=System.nanoTime();
        for(int i=0;i<20000;i++)rotation.take(players,12);
        System.out.println("PASS "+checks+" assertions; 150-player fairness, roster changes and rotated damage footprints.");
        System.out.printf(Locale.ROOT,"Pure targeting microbenchmark: 20000 selections in %.2f ms (not a Minecraft load test).%n",(System.nanoTime()-start)/1_000_000.0);
    }
}
