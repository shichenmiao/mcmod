package com.example.isekai_life.network;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import static com.example.isekai_life.guild.Guild.*;

public record RemoteBankActionPacket(String action){
    public void encode(FriendlyByteBuf b){b.writeUtf(action,48);}
    public static RemoteBankActionPacket decode(FriendlyByteBuf b){return new RemoteBankActionPacket(b.readUtf(48));}
    public void handle(Supplier<NetworkEvent.Context> ctx){
        ctx.get().setPacketHandled(true);
        var p=ctx.get().getSender();
        if(p==null)return;
        if(!IsekaiCurrency.remoteAllowed(p)){IsekaiCurrency.sync(p,0);return;}
        try{
            if(action.equals("auto")){
                person(p).putBoolean("autoDeposit",!person(p).getBoolean("autoDeposit"));
                IsekaiCurrency.sync(p,0);
            }else IsekaiCurrency.bank(p,action.split(" "));
        }catch(IllegalArgumentException|ArithmeticException ex){say(p,"金库操作失败 "+ex.getMessage());}
    }
}
