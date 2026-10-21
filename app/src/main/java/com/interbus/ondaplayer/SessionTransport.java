package com.interbus.ondaplayer;

import androidx.media3.common.*;

/** Android controllers and the WebView enter the same policy methods. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class SessionTransport extends ForwardingPlayer {
  interface Commands {
    void play();void pause();void stop();void next();void previous();void seek(long position);void select(int index,long position);
    void repeat(int mode);void shuffle(boolean enabled);void prepare();
  }
  private final Commands commands;
  SessionTransport(Player player,Commands commands){super(player);this.commands=commands;}
  @Override public Player.Commands getAvailableCommands(){return super.getAvailableCommands().buildUpon()
    .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
    .add(Player.COMMAND_SEEK_TO_PREVIOUS).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
    .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS).remove(Player.COMMAND_SET_MEDIA_ITEM).build();}
  @Override public boolean isCommandAvailable(int command){return getAvailableCommands().contains(command);}
  @Override public void play(){commands.play();}
  @Override public void pause(){commands.pause();}
  @Override public void setPlayWhenReady(boolean value){if(value)commands.play();else commands.pause();}
  @Override public void prepare(){commands.prepare();}
  @Override public void stop(){commands.stop();}
  @Override public void seekToNext(){commands.next();}
  @Override public void seekToNextMediaItem(){commands.next();}
  @Override public void seekToPrevious(){commands.previous();}
  @Override public void seekToPreviousMediaItem(){commands.previous();}
  @Override public void seekTo(long position){commands.seek(position);}
  @Override public void seekTo(int index,long position){commands.select(index,position==C.TIME_UNSET?0:position);}
  @Override public void seekToDefaultPosition(){commands.seek(0);}
  @Override public void seekToDefaultPosition(int index){commands.select(index,0);}
  @Override public void seekForward(){commands.seek(getCurrentPosition()+10000);}
  @Override public void seekBack(){commands.seek(getCurrentPosition()-10000);}
  @Override public void setRepeatMode(int mode){commands.repeat(mode);}
  @Override public void setShuffleModeEnabled(boolean enabled){commands.shuffle(enabled);}
}
