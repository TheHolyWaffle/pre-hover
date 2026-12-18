package com.theholywaffle.prehover;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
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

	@Test
	public void theHeaderIsReadPastOtherChunksAndExtensiblePcm() throws Exception
	{
		// 1 s of 16-bit mono at 8 kHz after a LIST chunk of odd length, which RIFF pads to even.
		assertNull(ReadySounds.unplayable(rawWav(1, 16, 16000, true, false)));
		assertNull(ReadySounds.unplayable(rawWav(0xFFFE, 16, 16000, false, true)));
		assertTrue(ReadySounds.unplayable(rawWav(0xFFFE, 16, 16000 * (ReadySounds.MAX_CUSTOM_SECONDS + 1), false, true))
			.contains("seconds"));
		// IEEE float.
		assertTrue(ReadySounds.unplayable(rawWav(3, 32, 16000, false, false)).contains("16-bit"));
		byte[] whole = readAll(rawWav(1, 16, 16000, true, false));
		assertTrue(ReadySounds.unplayable(new ByteArrayInputStream(Arrays.copyOf(whole, 30))).contains("WAV"));
		assertTrue(ReadySounds.unplayable(new ByteArrayInputStream(new byte[0])).contains("WAV"));
	}

	/** A mono 8 kHz WAV's header and {@code dataBytes} of silence, written by hand. */
	private static InputStream rawWav(int encoding, int bits, int dataBytes, boolean listChunk, boolean extensible)
	{
		int fmtSize = extensible ? 40 : 16;
		ByteBuffer b = ByteBuffer.allocate(12 + 8 + fmtSize + (listChunk ? 8 + 4 : 0) + 8 + dataBytes)
			.order(ByteOrder.LITTLE_ENDIAN);
		b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(b.capacity() - 8).put("WAVE".getBytes(StandardCharsets.US_ASCII));
		b.put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(fmtSize);
		int frame = bits / 8;
		b.putShort((short) encoding).putShort((short) 1).putInt(8000).putInt(8000 * frame).putShort((short) frame)
			.putShort((short) bits);
		if (extensible)
		{
			b.putShort((short) 22).putShort((short) bits).putInt(0).putShort((short) 1).put(new byte[14]);
		}
		if (listChunk)
		{
			b.put("LIST".getBytes(StandardCharsets.US_ASCII)).putInt(3).put(new byte[4]);
		}
		b.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(dataBytes);
		return new ByteArrayInputStream(b.array());
	}

	private static byte[] readAll(InputStream in) throws Exception
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		for (int n; (n = in.read(buf)) > 0; )
		{
			out.write(buf, 0, n);
		}
		return out.toByteArray();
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
