package com.theholywaffle.prehover;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.ScheduledExecutorService;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import net.runelite.api.Client;
import net.runelite.client.audio.AudioPlayer;
import net.runelite.client.util.Filepath;
import org.junit.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

public class ReadySoundsTest
{
	@Test
	public void everyChimeIsAWavJavaSoundReads() throws Exception
	{
		for (ReadySound sound : ReadySound.values())
		{
			if (sound == ReadySound.CUSTOM)
			{
				assertTrue(sound.getFile() == null && sound.getEffect() < 0);
				continue;
			}
			if (sound.getFile() == null)
			{
				assertTrue(sound + " plays a game sound", sound.getEffect() > 0);
				continue;
			}
			InputStream in = ReadySounds.class.getResourceAsStream(sound.getFile());
			assertNotNull(sound.getFile(), in);
			try (AudioInputStream audio = AudioSystem.getAudioInputStream(new BufferedInputStream(in)))
			{
				AudioFormat format = audio.getFormat();
				assertEquals(AudioFormat.Encoding.PCM_SIGNED, format.getEncoding());
				assertEquals(16, format.getSampleSizeInBits());
				assertEquals(1, format.getChannels());
			}
		}
	}

	@Test
	public void aShortPcmWavMakesACustomSound() throws Exception
	{
		assertNull(ReadySounds.unplayable(wav(new AudioFormat(44100, 16, 2, true, false), 1)));
		assertNull(ReadySounds.unplayable(wav(new AudioFormat(22050, 8, 1, false, false), 1)));
		assertNull(ReadySounds.unplayable(new BufferedInputStream(
			ReadySounds.class.getResourceAsStream(ReadySound.CHIME_1.getFile()))));
	}

	@Test
	public void anMp3ALongSoundOrAnUnusualWavIsRefusedWithWhy() throws Exception
	{
		// An MP3 starts with an ID3 tag or a frame sync.
		byte[] mp3 = new byte[4096];
		mp3[0] = 'I';
		mp3[1] = 'D';
		mp3[2] = '3';
		mp3[3] = 3;
		assertTrue(ReadySounds.unplayable(new ByteArrayInputStream(mp3)).contains("WAV"));
		assertTrue(ReadySounds.unplayable(wav(new AudioFormat(8000, 16, 1, true, false),
			ReadySounds.MAX_CUSTOM_SECONDS + 1)).contains("seconds"));
		assertTrue(ReadySounds.unplayable(wav(new AudioFormat(AudioFormat.Encoding.PCM_FLOAT, 8000, 32, 1, 4, 8000,
			false), 1)).contains("16-bit"));
	}

	/** {@code seconds} of silence in {@code format}, as a WAV file. */
	private static InputStream wav(AudioFormat format, int seconds) throws Exception
	{
		int frames = (int) format.getFrameRate() * seconds;
		byte[] pcm = new byte[frames * format.getFrameSize()];
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(pcm), format, frames), AudioFileFormat.Type.WAVE,
			out);
		return new ByteArrayInputStream(out.toByteArray());
	}

	@Test
	public void aCustomSoundNotPickedYetPlaysTheDefault() throws Exception
	{
		AudioPlayer player = mock(AudioPlayer.class);
		ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
		doAnswer(i ->
		{
			((Runnable) i.getArgument(0)).run();
			return null;
		}).when(executor).execute(any());
		ReadySounds sounds = new ReadySounds(mock(Client.class), player, executor);

		sounds.play(ReadySound.CUSTOM, 100);
		verify(player).play(ReadySounds.class, ReadySound.DEFAULT.getFile(), 0f);
		verify(player, never()).play(any(Filepath.class), anyFloat());
	}

	@Test
	public void theSettingGoesBackFromCustomToTheSoundBeforeOrTheDefault()
	{
		assertEquals(ReadySound.BELL, PreHoverPlugin.soundBefore("BELL"));
		assertNull(PreHoverPlugin.soundBefore(null));
		assertNull(PreHoverPlugin.soundBefore("CUSTOM"));
		assertNull(PreHoverPlugin.soundBefore("REMOVED_LONG_AGO"));
	}

	@Test
	public void volumeIsGainBelowTheFilesOwnLoudness()
	{
		assertEquals(0, ReadySounds.gain(100), 1e-6);
		assertEquals(-6.02, ReadySounds.gain(50), 0.01);
		assertEquals(-20, ReadySounds.gain(10), 1e-4);
	}
}
