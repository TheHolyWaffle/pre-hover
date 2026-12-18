package com.theholywaffle.prehover;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.SoundEffectID;

/**
 * The sound played as a highlight starts to glow: a chime shipped with the plugin, or one of the game's own sound
 * effects. Stored by constant name in the config and in each target's style, so never rename one.
 */
@Getter
@RequiredArgsConstructor
public enum ReadySound
{
	CHIME_1("Chime 1", "sounds/chime-1.wav", -1),
	CHIME_2("Chime 2", "sounds/chime-2.wav", -1),
	CHIME_3("Chime 3", "sounds/chime-3.wav", -1),
	CHIME_4("Chime 4", "sounds/chime-4.wav", -1),
	BOOP("Boop", null, SoundEffectID.INTERFACE_SELECT1),
	BLOOP("Bloop", null, SoundEffectID.GE_COLLECT_ITEMS),
	POP("Pop", null, SoundEffectID.PICK),
	PLOP("Plop", null, SoundEffectID.GE_UP_AMOUNT),
	TINKLE("Tinkle", null, SoundEffectID.GE_COLLECT_COINS),
	TWINKLE("Twinkle", null, SoundEffectID.PRAYER_DRAIN),
	DING("Ding", null, SoundEffectID.GE_TRADE_OK),
	BELL("Bell", null, SoundEffectID.TOWN_CRIER_RING_BELL_UP),
	/** A WAV the player picked, copied into the plugin's folder. */
	CUSTOM("Custom", null, -1);

	/** The settings' default, and what plays when the custom sound can't. */
	public static final ReadySound DEFAULT = CHIME_1;

	private final String label;
	/** The WAV, next to this class; null for a game sound or {@link #CUSTOM}. */
	private final String file;
	/** The game's sound effect; -1 for a WAV. */
	private final int effect;

	@Override
	public String toString()
	{
		return label;
	}
}
