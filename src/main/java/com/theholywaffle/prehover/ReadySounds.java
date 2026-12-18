package com.theholywaffle.prehover;

import java.awt.Component;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import javax.inject.Inject;
import javax.inject.Singleton;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.UnsupportedAudioFileException;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.SoundEffectVolume;
import net.runelite.client.audio.AudioPlayer;
import net.runelite.client.util.Filepath;

/**
 * Plays a {@link ReadySound}: the game's sound effects on the client thread, the WAVs off it. Keeps the custom sound,
 * a copy of the WAV the player picked, in the plugin's folder.
 */
@Slf4j
@Singleton
class ReadySounds
{
	/** A custom sound plays whole, loaded into memory: keep it short. */
	static final int MAX_CUSTOM_SECONDS = 5;
	private static final String CUSTOM_FILE = "custom-sound.wav";

	private final Client client;
	private final AudioPlayer audioPlayer;
	private final ScheduledExecutorService executor;
	/** Where the custom sound is kept; null until the plugin's folder is known. */
	private volatile Filepath custom;
	/** Whether {@link #custom} holds a sound that played or was checked: else {@link ReadySound#CUSTOM} plays the default. */
	private volatile boolean customReady;

	@Inject
	ReadySounds(Client client, AudioPlayer audioPlayer, ScheduledExecutorService executor)
	{
		this.client = client;
		this.audioPlayer = audioPlayer;
		this.executor = executor;
	}

	/** The plugin's own folder, where the custom sound is kept. */
	void setFolder(Filepath folder)
	{
		Filepath file = folder.joinSegment(CUSTOM_FILE);
		custom = file;
		executor.execute(() -> customReady = file.isFile());
	}

	/**
	 * Client thread. {@code volume} 0–100; the game's own sound effect volume doesn't apply, so a muted game still
	 * plays it. A custom sound that can't play, not picked yet or gone since, plays {@link ReadySound#DEFAULT} instead.
	 */
	void play(ReadySound sound, int volume)
	{
		if (volume <= 0)
		{
			return;
		}
		if (sound.getEffect() >= 0)
		{
			client.playSoundEffect(sound.getEffect(), Math.round(volume * SoundEffectVolume.HIGH / 100f));
			return;
		}
		Filepath file = custom;
		boolean own = sound == ReadySound.CUSTOM && customReady;
		// Opening the clip reads the whole file.
		executor.execute(() ->
		{
			if (own)
			{
				try
				{
					audioPlayer.play(file, gain(volume));
					return;
				}
				catch (IOException | UnsupportedAudioFileException | LineUnavailableException e)
				{
					log.debug("The custom sound can't play, so the default does", e);
					customReady = false;
				}
			}
			ReadySound bundled = sound == ReadySound.CUSTOM ? ReadySound.DEFAULT : sound;
			try
			{
				audioPlayer.play(ReadySounds.class, bundled.getFile(), gain(volume));
			}
			catch (IOException | UnsupportedAudioFileException | LineUnavailableException e)
			{
				log.warn("Couldn't play {}", bundled, e);
			}
		});
	}

	/**
	 * Swing thread. Asks for a WAV; one Pre-Hover can play replaces the custom sound and plays at {@code volume}, else
	 * the player is told why not. When none is picked (cancelled, refused, or not copied), {@code notPicked} runs, on the
	 * Swing thread, to put back what was picked before: always, unless {@code replacing} the custom sound and the one
	 * there was still plays.
	 */
	void chooseCustom(Component parent, int volume, boolean replacing, Runnable notPicked)
	{
		// Picking Custom asks for a file now: only one that plays keeps it. Replacing keeps the one there was.
		Runnable failed = () ->
		{
			if (!replacing || !customReady)
			{
				notPicked.run();
			}
		};
		Filepath file = custom;
		if (file == null)
		{
			notPicked.run();
			return;
		}
		Component owner = parent != null ? parent : client.getCanvas();
		List<Filepath> picked = new Filepath.Chooser()
			.setIsOpen()
			.setAcceptsFiles()
			// The chooser can't preselect its filter or drop "All Files": the title says it, the check refuses others.
			.setDialogTitle("Pre-Hover: pick a WAV sound")
			.addExtensionFilter("WAV sounds", "wav")
			.showDialog(owner);
		if (picked == null || picked.isEmpty())
		{
			failed.run();
			return;
		}
		Filepath source = picked.get(0);
		executor.execute(() ->
		{
			String problem;
			try (InputStream in = new BufferedInputStream(source.openInputStream()))
			{
				problem = unplayable(in);
			}
			catch (IOException e)
			{
				problem = "Pre-Hover couldn't read " + source.getFileName() + ".";
			}
			if (problem == null && !keep(source, file))
			{
				problem = "Pre-Hover couldn't keep a copy of " + source.getFileName() + ".";
			}
			if (problem != null)
			{
				String message = problem;
				SwingUtilities.invokeLater(() ->
				{
					JOptionPane.showMessageDialog(owner, message, "Pre-Hover", JOptionPane.WARNING_MESSAGE);
					failed.run();
				});
				return;
			}
			customReady = true;
			play(ReadySound.CUSTOM, volume);
		});
	}

	/**
	 * Copies {@code source} to {@code file} by way of a temporary file beside it, so a copy that fails half way leaves
	 * the custom sound there was. False when it failed.
	 */
	private static boolean keep(Filepath source, Filepath file)
	{
		Filepath partial = null;
		try
		{
			// The plugin's folder is only made once something goes in it.
			file.getParent().createDirectories();
			partial = file.getParent().createTempFile("custom-sound", ".part");
			source.copyTo(partial, StandardCopyOption.REPLACE_EXISTING);
			partial.moveTo(file, StandardCopyOption.REPLACE_EXISTING);
			return true;
		}
		catch (IOException e)
		{
			log.warn("Couldn't keep the custom sound {}", source.getFileName(), e);
			if (partial != null)
			{
				try
				{
					partial.deleteIfExists();
				}
				catch (IOException ignored)
				{
					// Left over in the plugin's folder; harmless.
				}
			}
			return false;
		}
	}

	/** Why Pre-Hover can't use {@code in} as its custom sound; null when it can. */
	static String unplayable(InputStream in) throws IOException
	{
		try (AudioInputStream audio = AudioSystem.getAudioInputStream(in))
		{
			AudioFormat format = audio.getFormat();
			boolean pcm = AudioFormat.Encoding.PCM_SIGNED.equals(format.getEncoding())
				|| AudioFormat.Encoding.PCM_UNSIGNED.equals(format.getEncoding());
			if (!pcm || format.getSampleSizeInBits() > 16)
			{
				return "Pre-Hover can't play this kind of WAV. Save it as 16-bit PCM and pick it again.";
			}
			if (audio.getFrameLength() > format.getFrameRate() * MAX_CUSTOM_SECONDS)
			{
				return "Pick a sound of " + MAX_CUSTOM_SECONDS + " seconds or less.";
			}
			return null;
		}
		catch (UnsupportedAudioFileException e)
		{
			return "Pre-Hover can only play WAV files, not MP3 or others. Convert it to WAV and pick it again.";
		}
	}

	/** Whether the custom sound has a file that plays. */
	boolean hasCustom()
	{
		return customReady;
	}

	/** Decibels for {@code volume} percent of the file's own loudness. */
	static float gain(int volume)
	{
		return (float) (20 * Math.log10(volume / 100.0));
	}
}
