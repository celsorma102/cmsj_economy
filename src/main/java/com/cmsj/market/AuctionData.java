package com.cmsj.market;

import com.cmsj.CMSJ_economy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Leilões de itens raros, salvos em {@code <mundo>/data/cmsj_economy/auction.dat}. */
public class AuctionData extends SavedData {

	/**
	 * Um leilão. O lance atual ({@code bid}) é de um jogador ({@code leader}) ou do rival da IA
	 * ({@code rivalLeads}); sem nenhum dos dois, ainda ninguém deu lance e {@code bid} é o lance mínimo.
	 * O dinheiro do jogador que lidera fica retido até alguém cobrir o lance.
	 */
	public static final class Auction {
		static final Codec<Auction> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(a -> a.id),
				ItemStack.CODEC.fieldOf("stack").forGetter(a -> a.stack),
				Codec.LONG.fieldOf("bid").forGetter(a -> a.bid),
				UUIDUtil.STRING_CODEC.optionalFieldOf("leader").forGetter(a -> Optional.ofNullable(a.leader)),
				Codec.STRING.optionalFieldOf("leader_name", "").forGetter(a -> a.leaderName),
				Codec.BOOL.fieldOf("rival_leads").forGetter(a -> a.rivalLeads),
				Codec.STRING.fieldOf("rival").forGetter(a -> a.rival),
				Codec.LONG.fieldOf("rival_max").forGetter(a -> a.rivalMax),
				Codec.INT.fieldOf("hours_left").forGetter(a -> a.hoursLeft),
				Codec.INT.optionalFieldOf("bids", 0).forGetter(a -> a.bids)
		).apply(i, Auction::new));

		public final int id;
		public final ItemStack stack;
		public long bid;
		public UUID leader;
		public String leaderName;
		public boolean rivalLeads;
		public final String rival;
		/** Até quanto o rival paga (secreto). */
		public final long rivalMax;
		public int hoursLeft;
		public int bids;

		private Auction(int id, ItemStack stack, long bid, Optional<UUID> leader, String leaderName, boolean rivalLeads,
				String rival, long rivalMax, int hoursLeft, int bids) {
			this(id, stack, bid, leader.orElse(null), leaderName, rivalLeads, rival, rivalMax, hoursLeft, bids);
		}

		public Auction(int id, ItemStack stack, long bid, UUID leader, String leaderName, boolean rivalLeads,
				String rival, long rivalMax, int hoursLeft, int bids) {
			this.id = id;
			this.stack = stack;
			this.bid = bid;
			this.leader = leader;
			this.leaderName = leaderName;
			this.rivalLeads = rivalLeads;
			this.rival = rival;
			this.rivalMax = rivalMax;
			this.hoursLeft = hoursLeft;
			this.bids = bids;
		}

		public boolean hasBid() {
			return leader != null || rivalLeads;
		}
	}

	private static final Codec<AuctionData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Auction.CODEC.listOf().optionalFieldOf("auctions", List.of()).forGetter(d -> d.auctions),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, ItemStack.CODEC.listOf()).optionalFieldOf("pending", Map.of())
					.forGetter(d -> d.pending),
			Codec.INT.optionalFieldOf("next_id", 1).forGetter(d -> d.nextId),
			Codec.LONG.optionalFieldOf("last_end", -100L).forGetter(d -> d.lastEnd),
			Codec.LONG.optionalFieldOf("last_start", -100L).forGetter(d -> d.lastStart),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT).optionalFieldOf("wins", Map.of()).forGetter(d -> d.wins)
	).apply(i, AuctionData::new));

	public static final SavedDataType<AuctionData> TYPE = new SavedDataType<>(
			CMSJ_economy.id("auction"),
			AuctionData::new,
			CODEC,
			null
	);

	public final List<Auction> auctions;
	/** Itens ganhos com o jogador fora do mundo: entregues quando ele entra. */
	public final Map<UUID, List<ItemStack>> pending;
	public int nextId;
	/** Hora em que o último leilão terminou. */
	public long lastEnd;
	/** Hora em que o último leilão começou (base do intervalo entre leilões). */
	public long lastStart;
	public final Map<UUID, Integer> wins;

	public AuctionData() {
		this(List.of(), Map.of(), 1, -100L, -100L, Map.of());
	}

	private AuctionData(List<Auction> auctions, Map<UUID, List<ItemStack>> pending, int nextId, long lastEnd,
			long lastStart, Map<UUID, Integer> wins) {
		this.auctions = new ArrayList<>(auctions);
		this.pending = new HashMap<>();
		pending.forEach((k, v) -> this.pending.put(k, new ArrayList<>(v)));
		this.nextId = nextId;
		this.lastEnd = lastEnd;
		this.lastStart = lastStart;
		this.wins = new HashMap<>(wins);
	}

	public void markDirty() {
		setDirty();
	}
}
