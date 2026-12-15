package com.example.isekai_life.enchanting;

import com.example.isekai_life.profession.*;

public final class RunicChecks {
    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
    public static void run() {
        var old=new net.minecraft.nbt.CompoundTag();
        old.putInt("hits",5);
        var legacy=ExcavationBoard.load(old);
        check(legacy.stage(0)==3 && legacy.stage(1)==0 && legacy.stage(2)==3,"legacy");
        for (int i=0;i<30;i++) {
            var b=new ExcavationBoard(42,false,0);
            for (int j=1;j<=3;j++) {
                b=ExcavationBoard.load(b.hit(i).save());
                check(b.stage(i)==j && b.hits()==(j==3?1<<i:0),"cracks");
            }
            check(b.hit(i)==b,"finished cell");
        }
        for (var type:AffixCatalog.values()) {
            check(!type.descKey().isEmpty(),"description");
            for (int lv=1;lv<=type.max;lv++) check(type.effectValue(lv)>type.effectValue(lv-1),"scaling");
            check(type.effectValue(100)==type.effectValue(type.max),"cap");
        }
        boolean temper = false;
        for (int n=0; n<10000; n++) {
            var b = new ExcavationBoard(n, n%2==0, 0);
            var deposits = b.deposits(547);
            check(deposits.size()>=2 && deposits.size()<=3,"deposit count");
            int mask = 0;
            for (var d : deposits) {
                check((d.mask() & mask)==0 && d.mask()>>>30==0 && Integer.bitCount(d.mask())==4,"placement");
                mask |= d.mask();
                if (d.type()==AffixCatalog.TEMPER) {
                    check(b.tinkers(),"exclusive pool");
                    temper = true;
                }
                var next = b;
                for (int i=0; i<30; i++) if ((d.mask() & (1<<i))!=0) {
                    check(!d.complete(next.hits()),"premature completion");
                    next = next.reveal(i);
                    check(next.reveal(i)==next,"duplicate hit");
                }
                check(d.complete(next.hits()),"completion");
                if (n<100) {
                    var restored = ExcavationBoard.load(next.save());
                    check(restored.equals(next) && restored.deposits(547).equals(deposits),"reload");
                }
            }
            check(b.reveal(-1)==b && b.reveal(30)==b,"bounds");
        }
        check(temper,"missing TConstruct pool");
        for (int n=1;n<=8;n++) {
            check(Math.abs(RunicResearch.progress(50,n,false)-100.0/(1+n))<1e-8,"study");
            check(Math.abs(RunicResearch.progress(50,n,true)-150.0/(1+n))<1e-8,"bonus");
        }
        for (var a : AffixCatalog.values()) {
            var entry = a.at(2,12.5);
            check(entry.equals(WeaponAffixHelper.read(entry.save())),"affix round trip");
        }
        check(TalentCatalog.of(Profession.RUNESMITH).size()==4,"talents");
        System.out.println("RunicChecks passed (10000 boards)");
    }
}
