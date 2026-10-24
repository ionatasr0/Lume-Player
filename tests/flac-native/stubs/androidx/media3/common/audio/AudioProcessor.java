package androidx.media3.common.audio;
import java.nio.ByteBuffer;import java.nio.ByteOrder;
/** Stub mínimo com a mesma forma do Media3 1.11.1 (só o que o OndaDspAudioProcessor usa). */
public interface AudioProcessor {
  final class AudioFormat {
    public static final AudioFormat NOT_SET=new AudioFormat(-1,-1,-1);
    public final int sampleRate,channelCount,encoding,bytesPerFrame;
    public AudioFormat(int sampleRate,int channelCount,int encoding){this.sampleRate=sampleRate;this.channelCount=channelCount;this.encoding=encoding;bytesPerFrame=encoding==2?2*channelCount:-1;}
  }
  final class UnhandledAudioFormatException extends Exception {public UnhandledAudioFormatException(AudioFormat f){super("Unhandled input format: "+f.encoding);}}
  final class StreamMetadata {public static final StreamMetadata DEFAULT=new StreamMetadata();}
  ByteBuffer EMPTY_BUFFER=ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder());
  AudioFormat configure(AudioFormat inputAudioFormat)throws UnhandledAudioFormatException;
  boolean isActive();void queueInput(ByteBuffer inputBuffer);void queueEndOfStream();ByteBuffer getOutput();boolean isEnded();void flush();void flush(StreamMetadata m);void reset();
}
