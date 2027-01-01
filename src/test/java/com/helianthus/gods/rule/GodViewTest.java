package com.helianthus.gods.rule;

import com.helianthus.core.time.ManualClock;
import com.helianthus.gods.config.DealDef;
import com.helianthus.gods.config.Effect;
import com.helianthus.gods.config.God;
import com.helianthus.gods.config.GodDef;
import com.helianthus.gods.config.GodsConfig;
import com.helianthus.gods.config.GodsSettings;
import com.helianthus.gods.config.Weighting;
import com.helianthus.gods.state.ActiveDeal;
import com.helianthus.gods.state.PlayerGodState;
import com.helianthus.stages.client.GodScreenState;
import com.helianthus.stages.network.GodAnswerPacket;
import com.helianthus.stages.network.GodScreenPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GodViewTest
{
    private static final UUID PLAYER = new UUID(1, 2);
    private static final Weighting EVEN = new Weighting(1, 1);

    private final DealDef deal = new DealDef("trick", "Trick", "Well?", 1, true, List.of(new Effect(Effect.LEVELS, 5, null)),
            List.of(new Effect(Effect.LEVELS, 3, null)),
            List.of(new Effect(Effect.ITEM, 7777, "minecraft:nether_star"), new Effect(Effect.DEBT, 8888, null)), 60, 0, "secret_flag", null);
    private final God god = new God(new GodDef("tester", "Tester", "gold", "h", EVEN, EVEN, 0, 30, "Yes", "No"), List.of(), List.of(deal), List.of());
    private final GodsConfig config = new GodsConfig(List.of(), List.of(god), new GodsSettings(true));
    private final ManualClock clock = new ManualClock(1000);
    private final OfferBook book = new OfferBook(clock);
    private final PlayerGodState state = new PlayerGodState();

    @Test
    void offerIsBoundToItsTokenAndPlayerAndClosesOnce()
    {
        open("a");
        assertTrue(book.find(PLAYER, "b").isEmpty());
        assertTrue(book.find(new UUID(3, 4), "a").isEmpty());
        assertTrue(book.find(PLAYER, "a").isPresent());
        open("b");
        assertTrue(book.find(PLAYER, "a").isEmpty(), "a replaced offer is still open");
        book.close(PLAYER);
        assertTrue(book.find(PLAYER, "b").isEmpty());
    }

    @Test
    void offerExpiresWithTheClock()
    {
        open("a");
        clock.advance(29_999);
        assertTrue(book.find(PLAYER, "a").isPresent());
        clock.advance(1);
        assertTrue(book.find(PLAYER, "a").isEmpty());
    }

    @Test
    void payloadHasTheVisibleCostLineButNoTraceOfHiddenOnes()
    {
        state.addActive(new ActiveDeal("tester", "trick", 61_000, -13));
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        new GodScreenPacket(view(), true).encode(buf);
        String payload = buf.toString(StandardCharsets.UTF_8);
        assertTrue(payload.contains("Cost: 3 levels"));
        for (String secret : List.of("7777", "8888", "nether", "secret_flag", "idden", "decepti", "-13"))
            assertFalse(payload.contains(secret), secret);

        // The same deal without its hidden side gives the same payload
        DealDef honest = new DealDef(deal.id(), deal.name(), deal.pitch(), 1, false, deal.gain(), deal.cost(), List.of(), 60, 0, null, null);
        book.open(PLAYER, "a", god, DealRules.quote(god, honest, null));
        FriendlyByteBuf honestBuf = new FriendlyByteBuf(Unpooled.buffer());
        new GodScreenPacket(GodView.of("tester", GodView.Notice.OFFERED, "", offer(), config, state, clock.nowEpochMs()), true).encode(honestBuf);
        assertEquals(honestBuf, buf);
    }

    @Test
    void packetsRoundTrip()
    {
        state.addActive(new ActiveDeal("tester", "trick", 61_000, 2));
        state.addActive(new ActiveDeal("removed_god", "old", 61_000, 0));
        state.addDebt("tester", 4);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        GodScreenPacket packet = new GodScreenPacket(view(), false);
        packet.encode(buf);
        assertEquals(packet, GodScreenPacket.decode(buf));
        assertEquals(List.of(new GodView.Pact("Tester", "gold", "Trick", 60_000), new GodView.Pact("removed_god", "white", "old", 60_000)),
                packet.view().pacts());
        assertEquals(List.of(new GodView.Debt("Tester", "gold", 4)), packet.view().debts());

        GodAnswerPacket answer = new GodAnswerPacket(Long.toHexString(-1L), true);
        answer.encode(buf);
        assertEquals(answer, GodAnswerPacket.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void screenAnswersOncePerViewAndNotAfterExpiry()
    {
        GodScreenState screen = new GodScreenState(clock, view());
        assertEquals(Optional.of("a"), screen.answer());
        assertEquals(Optional.empty(), screen.answer(), "a double click sent two answers");
        screen.update(view());
        assertTrue(screen.canAnswer());
        clock.advance(29_001);
        assertEquals(1, screen.secondsLeft(30_000));
        clock.advance(999);
        assertEquals(0, screen.secondsLeft(30_000));
        assertEquals(Optional.empty(), screen.answer());
    }

    private void open(String token)
    {
        book.open(PLAYER, token, god, DealRules.quote(god, deal, null));
    }

    private Optional<GodView.Offer> offer()
    {
        return book.current(PLAYER).map(open -> GodView.Offer.of(open, "Well?", "Yes", "No", clock.nowEpochMs()));
    }

    private GodView view()
    {
        open("a");
        return GodView.of("tester", GodView.Notice.OFFERED, "", offer(), config, state, clock.nowEpochMs());
    }
}
