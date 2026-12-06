package io.github.apaceproject.creatormod.adventure;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * The creator wand — the end of typing coordinates. {@code /adventure wand}
 * hands out a named stick carrying the NBT marker {@code apace:{wand:1b}};
 * right-clicking a block with it reports the block's position in chat with a
 * click-to-copy button, and shift+right-clicking a second block completes the
 * area from the remembered first end (the exact position and area syntax the
 * trigger DSL uses — see docs/triggers.md).
 *
 * <p>The message and state logic is pure (see {@link #click}), so it is
 * unit-testable without a live world; the wand click itself is hooked in
 * {@code ServerPlayerInteractionManagerMixin} — the interaction is cancelled
 * (the block must not activate) and the client's predicted block change is
 * re-synced, exactly how vanilla rejects interactions it denies. The first
 * end of an area is remembered per player on the server (like the playtest
 * sessions in {@code AdventureRuntime}); it never persists anywhere.
 */
public final class CreatorWand {
	/** The wand's display name. */
	public static final String NAME = "Apace Wand";
	/** The marker sub-compound on the wand stack: {@code apace:{wand:1b}}. */
	public static final String NBT_KEY = "apace";
	/** The marker inside {@link #NBT_KEY}: {@code apace:{wand:1b}}. */
	public static final String WAND_KEY = "wand";

	/** The remembered first end of an area, per player (server side). */
	private static final Map<UUID, Pos> FIRST_END = new ConcurrentHashMap<>();

	private CreatorWand() {
	}

	// --- the pure click logic (unit-tested) ----------------------------------

	/** What one wand click reports: the chat line and the clipboard value. */
	public record Click(String line, String copy) {
	}

	/** One click's outcome: the report plus the remembered first end afterwards. */
	public record Outcome(Click report, @Nullable Pos stored) {
	}

	/**
	 * The pure state machine behind one wand click. A plain click remembers
	 * the position as the first end of a future area and reports it. A
	 * shift+click completes the area from a remembered first end — reporting
	 * both ends and clearing the memory (the next plain click starts fresh) —
	 * or, with nothing remembered, acts as the first click and says so.
	 */
	public static Outcome click(@Nullable Pos stored, Pos clicked, boolean sneaking) {
		if (sneaking && stored != null) {
			return new Outcome(new Click(
					"Wand area: " + stored + " .. " + clicked,
					stored + ", " + clicked), null);
		}
		if (sneaking) {
			return new Outcome(new Click(
					"Wand first corner: " + clicked
							+ " — shift+click the opposite corner for an area",
					clicked.toString()), clicked);
		}
		return new Outcome(new Click("Wand: " + clicked, clicked.toString()), clicked);
	}

	/**
	 * The chat line for one click: the report in green, then the aqua
	 * {@code [Copy …]} button that puts the value on the clipboard
	 * (Yarn 1.20.4: {@code ClickEvent.Action.COPY_TO_CLIPBOARD}).
	 */
	public static Text chatMessage(Click report) {
		return Text.literal(report.line()).formatted(Formatting.GREEN)
				.append(copyButton(report.copy()));
	}

	/** The clickable {@code [Copy x y z]} piece of one wand message. */
	public static MutableText copyButton(String value) {
		return Text.literal(" [Copy " + value + "]").styled(style -> style
				.withColor(Formatting.AQUA)
				.withUnderline(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, value)));
	}

	// --- the wand item ---------------------------------------------------------

	/** The marker compound the wand stack carries under {@link #NBT_KEY}. */
	public static NbtCompound wandMarker() {
		NbtCompound marker = new NbtCompound();
		marker.putBoolean(WAND_KEY, true);
		return marker;
	}

	/** Whether an {@code apace} sub-compound marks the stack as the wand. */
	public static boolean isMarked(@Nullable NbtCompound marker) {
		return marker != null && marker.getBoolean(WAND_KEY);
	}

	/**
	 * The wand stack: a named stick carrying the marker compound —
	 * {@code {apace:{wand:1b}}} under its custom data. The registry-backed
	 * {@code ItemStack} calls are deliberately kept in this thin wrapper: the
	 * plain unit-test classpath cannot populate the vanilla registries (see
	 * build.gradle), so only the marker logic above is unit-tested.
	 */
	public static ItemStack wandStack() {
		ItemStack stack = new ItemStack(Items.STICK);
		stack.setCustomName(Text.literal(NAME).formatted(Formatting.AQUA));
		stack.setSubNbt(NBT_KEY, wandMarker());
		return stack;
	}

	/** Whether the stack is the creator wand (the NBT marker decides). */
	public static boolean isWand(ItemStack stack) {
		return !stack.isEmpty() && isMarked(stack.getSubNbt(NBT_KEY));
	}

	// --- the server-side click hook (from ServerPlayerInteractionManagerMixin) ---

	/**
	 * Handles one right-click with the wand: records the position, tells the
	 * player and cancels the interaction. The clicked cell (and the face cell
	 * a placement would have changed) is re-synced explicitly, so a locally
	 * predicted lever flip or door swing — the client does not know the wand
	 * cancels — snaps back to the true, unchanged block state, the same way
	 * vanilla rejects interactions it denies.
	 *
	 * @return {@link ActionResult#PASS} — the interaction stays unaccepted, so
	 *         nothing else server-side acts on it either
	 */
	public static ActionResult onUse(ServerPlayerEntity player, ServerWorld world,
			BlockHitResult hitResult) {
		BlockPos pos = hitResult.getBlockPos();
		Outcome outcome = click(FIRST_END.get(player.getUuid()),
				new Pos(pos.getX(), pos.getY(), pos.getZ()), player.isSneaking());
		if (outcome.stored() == null) {
			FIRST_END.remove(player.getUuid());
		} else {
			FIRST_END.put(player.getUuid(), outcome.stored());
		}
		player.sendMessage(chatMessage(outcome.report()), false);
		player.networkHandler.sendPacket(new BlockUpdateS2CPacket(world, pos));
		player.networkHandler.sendPacket(new BlockUpdateS2CPacket(
				world, pos.offset(hitResult.getSide())));
		return ActionResult.PASS;
	}
}
