package com.example.j35a.client.compat;

import com.example.j35a.client.FlashbackCameraProbe;
import com.example.j35a.visual.CameraMove;
import com.example.j35a.visual.MulticamView;
import com.example.j35a.visual.ReplayCameraEvents;
import com.example.j35a.visual.ReplayCameraEvents.Kind;
import com.example.j35a.visual.ReplayCameraEvents.Shot;
import net.minecraft.client.resources.language.I18n;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Called only from an aircraft tracking key's Flashback timeline popup. */
final class FlashbackCameraMoves {
    private static Bindings bindings;
    private static boolean unavailable;

    private FlashbackCameraMoves() { }

    static void controls(Object frame, Object server, UUID target) {
        if (unavailable || server == null) return;
        try {
            if (bindings == null) bindings = new Bindings();
            bindings.draw(frame, server, target);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            // An incompatible editor must not disable fixed mounts or native tracking.
            unavailable = true;
            System.err.println("J35A Flashback move editor unavailable: " + error);
        }
    }

    /** All editor-specific symbols are resolved before the first edit. No Flashback dependency at launch. */
    private static final class Bindings {
        private static final String FB = "com.moulberry.flashback.";
        private final Class<?> timeline = Class.forName(FB + "editor.ui.windows.TimelineWindow");
        private final Field scene = field("editorScene"), state = field("editorState"), stamp = field("editorSceneStamp");
        private final Field index = field("editingKeyframeTrack"), tick = field("editingKeyframeTick");
        private final Field selection = field("selectedKeyframesList");
        private final Method selectedTicks = Class.forName(FB + "editor.SelectedKeyframes").getMethod("keyframeTicks");
        private final Method upgrade = timeline.getDeclaredMethod("upgradeToSceneWrite");
        private final Method current = state.getType().getMethod("getCurrentScene", long.class);
        private final Method dirty = state.getType().getMethod("markDirty");
        private final Method duration = Class.forName(FB + "playback.ReplayServer").getMethod("getTotalReplayTicks");
        private final Field tracks = scene.getType().getField("keyframeTracks");
        private final Field keys = Class.forName(FB + "state.KeyframeTrack").getField("keyframesByTick");
        private final Class<?> key = Class.forName(FB + "keyframe.Keyframe");
        private final Class<?> interpolation = Class.forName(FB + "keyframe.interpolation.InterpolationType");
        private final Method interpolate = key.getMethod("interpolationType", interpolation);
        private final Object linear = interpolation.getField("LINEAR").get(null), hold = interpolation.getField("HOLD").get(null);
        private final Method copy = key.getMethod("copy"), type = key.getMethod("keyframeType");
        private final Constructor<?> set = Class.forName(FB + "state.EditorSceneHistoryAction$SetKeyframe")
                .getConstructor(type.getReturnType(), int.class, int.class, key);
        private final Constructor<?> remove = Class.forName(FB + "state.EditorSceneHistoryAction$RemoveKeyframe")
                .getConstructor(type.getReturnType(), int.class, int.class);
        private final Constructor<?> entry = Class.forName(FB + "state.EditorSceneHistoryEntry")
                .getConstructor(List.class, List.class, String.class);
        private final Method push = scene.getType().getMethod("push", entry.getDeclaringClass());
        private final Class<?> gui = Class.forName("imgui.moulberry90.ImGui");
        private final Method text = gui.getMethod("text", String.class), button = gui.getMethod("button", String.class);
        private final Method sameLine = gui.getMethod("sameLine"), separator = gui.getMethod("separator");
        private CameraMove.Options choice=CameraMove.DEFAULT;
        private boolean press(String label) throws ReflectiveOperationException {
            return (boolean)button.invoke(null,label);
        }
        private void settings() throws ReflectiveOperationException {
            var override=FlashbackCameraProbe.takeOptions();
            if(override!=null) choice=override;
            int seconds=choice.seconds();
            boolean mirror=choice.mirror(), reverse=choice.reverse();
            if(press("-##j35a-shorter"))seconds=Math.max(1,seconds-1);
            sameLine.invoke(null);
            text.invoke(null,I18n.get("j35a.flashback.move.length",seconds));
            sameLine.invoke(null);
            if(press("+##j35a-longer"))seconds=Math.min(20,seconds+1);
            sameLine.invoke(null);
            if(press(I18n.get("j35a.flashback.move.reset"))) {
                seconds=4; mirror=false; reverse=false;
            }
            if(press(I18n.get("j35a.flashback.move."+(mirror?"mirrored":"mirror"))+"##j35a-mirror"))mirror=!mirror;
            sameLine.invoke(null);
            if(press(I18n.get("j35a.flashback.move."+(reverse?"reversed":"reverse"))+"##j35a-reverse"))reverse=!reverse;
            if(seconds!=choice.seconds() || mirror!=choice.mirror() || reverse!=choice.reverse())
                choice=new CameraMove.Options(seconds,mirror,reverse);
        }
        private final Method close = gui.getMethod("closeCurrentPopup");

        Bindings() throws ReflectiveOperationException {
            upgrade.setAccessible(true);
        }

        private Field field(String name) throws ReflectiveOperationException {
            Field f = timeline.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        }

        @SuppressWarnings("unchecked")
        private NavigableMap<Integer, ?> frames(Object active, int track) throws ReflectiveOperationException {
            List<?> list = (List<?>) tracks.get(active);
            if (track < 0 || track >= list.size()) return null;
            return (NavigableMap<Integer, ?>) keys.get(list.get(track));
        }

        private final EnumMap<Kind,Integer> occurrences=new EnumMap<>(Kind.class);
        private ReplayCameraEvents lastEvents;
        private int lastSelection;

        private void note(String key,Object... args) throws ReflectiveOperationException {
            text.invoke(null,I18n.get("j35a.flashback.auto."+key,args));
        }

        private boolean automatic(Object active,int track,int selected,Object frame,Object server,UUID target,
                                  NavigableMap<Integer,?> map,int last) throws ReflectiveOperationException {
            var events=FlashbackGearTimeline.events(server,target);
            if (events!=lastEvents || lastSelection!=selected) {
                occurrences.clear();
                lastSelection=selected;
                lastEvents=events;
            }
            if(FlashbackGearTimeline.loading(server)) {
                note("loading");
                return false;
            }
            boolean found=false;
            if(events!=null) for(Kind kind:Kind.values()) {
                var list=events.of(kind);
                if(list.isEmpty()) continue;
                if(!found) note("title");
                found=true;
                int i=occurrences.computeIfAbsent(kind,k->events.nearest(k,selected));
                if(list.size()>1) {
                    if(press("<##prev-"+kind)) i=(i+list.size()-1)%list.size();
                    sameLine.invoke(null);
                    text.invoke(null,(i+1)+"/"+list.size());
                    sameLine.invoke(null);
                    if(press(">##next-"+kind)) i=(i+1)%list.size();
                    occurrences.put(kind,i);
                    sameLine.invoke(null);
                }
                var event=list.get(i);
                int t=event.tick();
                String time=String.format(Locale.ROOT,"%02d:%02d.%02d",t/1200,t/20%60,t%20*5);
                String label=I18n.get("j35a.flashback.auto."+kind.name().toLowerCase(Locale.ROOT))+"  "+time;
                Shot shot=event.shot(choice);
                if(shot==null || shot.end()>last) {
                    note("short",label);
                    continue;
                }
                if(groupButton(active,track,selected,frame,shot,kind,t)) return true;
                sameLine.invoke(null);
                Integer conflict=shot.conflict(map,selected);
                if(conflict!=null) {
                    note("blocked",label,conflict);
                    continue;
                }
                if(press(label+"##j35a-auto-"+kind) || FlashbackCameraProbe.takeEvent(kind,selected)) {
                    insert(active,track,selected,last,frame,kind.move,label,shot);
                    close.invoke(null);
                    return true;
                }
                sameLine.invoke(null);
                note(shot.includes(selected)?"replace":"range",shot.start(),shot.end());
            }
            if(!found) note("none");
            return false;
        }

        void draw(Object frame, Object server, UUID target) throws ReflectiveOperationException {
            Object active = scene.get(null);
            int track = index.getInt(null), start = tick.getInt(null);
            if (active == null || start < 0) return;
            var map = frames(active, track);
            if (map == null || map.get(start) != frame) return;
            int last = (int) duration.invoke(server);
            List<?> selected = (List<?>) selection.get(null);
            separator.invoke(null);
            text.invoke(null, I18n.get("j35a.flashback.move.title"));
            settings();
            if (selected.size() != 1 || ((Collection<?>) selectedTicks.invoke(selected.getFirst())).size() != 1) {
                text.invoke(null, I18n.get("j35a.flashback.move.single"));
                return;
            }
            if (choice.fits(start,last,null)) {
                sameLine.invoke(null);
                if(groupButton(active,track,start,frame,new Shot(start,start+choice.ticks()),null,start)) return;
            }
            if(automatic(active,track,start,frame,server,target,map,last))return;
            separator.invoke(null);
            if (!choice.fits(start, last, map.higherKey(start))) {
                text.invoke(null, I18n.get(start + choice.ticks() > last
                        ? "j35a.flashback.move.short" : "j35a.flashback.move.blocked",choice.ticks()));
            } else {
                text.invoke(null, I18n.get("j35a.flashback.move.hint"));
                for (CameraMove move : CameraMove.values()) {
                    if (move.ordinal() % 2 == 1) sameLine.invoke(null);
                    String label = I18n.get(move.label);
                    if ((boolean) button.invoke(null, label) || FlashbackCameraProbe.takeMove(move, start)) {
                        insert(active, track, start, last, frame, move, label,new Shot(start,start+choice.ticks()));
                        close.invoke(null);
                        break;
                    }
                }
            }
            separator.invoke(null);
        }

        private Object movingKey(Object frame,CameraMove move,Shot shot,int time) throws ReflectiveOperationException {
            Object next = copy.invoke(frame);
            var p = choice.at(move,time-shot.start());
            FlashbackAircraftCamera.writePreset(next,new FlashbackAircraftCamera.Preset(
                    move.label,p.x(),p.y(),p.z(),p.yaw(),p.pitch()),p.pullback());
            interpolate.invoke(next,time==shot.end() ? hold : linear);
            return next;
        }

        private void insert(Object active,int track,int selected,int last,Object frame,CameraMove move,String label,Shot shot)
                throws ReflectiveOperationException {
            // The timeline owns a read stamp here. Use its upgrade path, then revalidate after the lock gap.
            upgrade.invoke(null);
            Object editor = state.get(null);
            if (current.invoke(editor, stamp.getLong(null)) != active) return;
            var map = frames(active, track);
            if (map==null || map.get(selected)!=frame || shot.start()<0 || shot.end()>last
                    || shot.conflict(map,selected)!=null) return;

            Object kind = type.invoke(frame);
            List<Object> undo = new ArrayList<>(), redo = new ArrayList<>();
            var times=new TreeSet<Integer>();
            for(int i=0;i<=CameraMove.INTERVALS;i++) times.add(shot.start()+i*choice.seconds());
            if(shot.includes(selected)) times.add(selected);
            for (int time:times) {
                Object next=movingKey(frame,move,shot,time);
                redo.add(set.newInstance(kind, track, time, next));
                undo.add(time==selected ? set.newInstance(kind,track,time,copy.invoke(frame))
                        : remove.newInstance(kind,track,time));
            }
            // push applies the entire redo list itself. The original map stays untouched until here.
            push.invoke(active, entry.newInstance(undo, redo, "J-35A · " + label));
            dirty.invoke(editor);
        }

        private SceneApi groups;

        private boolean groupButton(Object active,int track,int selected,Object frame,Shot shot,Kind kind,int anchor)
                throws ReflectiveOperationException {
            String id=kind==null?"MANUAL":kind.name();
            String label=I18n.get("j35a.flashback.group."+(kind==null?"manual":"button"));
            if(!press(label+"##j35a-group-"+id) && !FlashbackCameraProbe.takeGroup(id,selected)) return false;
            String message=I18n.get("j35a.flashback.group.failed");
            try {
                if(groups==null) groups=new SceneApi();
                upgrade.invoke(null);
                Object editor=state.get(null);
                long lock=stamp.getLong(null);
                if(current.invoke(editor,lock)==active) {
                    var map=frames(active,track);
                    // Occupied times in the original track are fine. Only read the selected target.
                    if(map!=null && map.get(selected)==frame) {
                        String prefix=groups.append(editor,lock,active,frame,shot,kind,anchor);
                        message=I18n.get("j35a.flashback.group.added",prefix);
                    }
                }
            } catch(ReflectiveOperationException | LinkageError | RuntimeException error) {
                System.err.println("J35A Flashback scene creation unavailable: "+error);
            }
            close.invoke(null);
            if(groups!=null) groups.overlay.invoke(null,message);
            else net.minecraft.client.Minecraft.getInstance().gui.setOverlayMessage(
                    net.minecraft.network.chat.Component.literal(message),false);
            return true;
        }

        /** Resolve scene editing only on demand so an older editor can still use single moves. */
        private final class SceneApi {
            private final Method scenes=state.getType().getMethod("getScenes",long.class);
            private final Method overlay=Class.forName(FB+"editor.ui.ReplayUI").getMethod("setInfoOverlay",String.class);
            private final Constructor<?> newScene=scene.getType().getConstructor(String.class);
            private final Field name=scene.getType().getField("name");
            private final Field start=scene.getType().getField("exportStartTicks"), end=scene.getType().getField("exportEndTicks");
            private final Class<?> track=keys.getDeclaringClass();
            private final Constructor<?> newTrack=track.getConstructor(type.getReturnType());
            private final Constructor<?> fov=Class.forName(FB+"keyframe.impl.FOVKeyframe").getConstructor(float.class);
            private final Field trackType=track.getField("keyframeType"), enabled=track.getField("enabled");
            private final Field title=track.getField("customName"), colour=track.getField("customColour");
            private final Method id=type.getReturnType().getMethod("id");
            private static final Set<String> CAMERA_TRACKS=Set.of("CAMERA","CAMERA_ORBIT","TRACK_ENTITY","CAMERA_SHAKE","FOV");

            SceneApi() throws ReflectiveOperationException { }

            @SuppressWarnings("unchecked")
            private Map<Integer,Object> keyMap(Object target) throws IllegalAccessException {
                return (Map<Integer,Object>)keys.get(target);
            }

            private void copyContext(Object active,List<Object> output) throws ReflectiveOperationException {
                for(Object source:(List<?>)tracks.get(active)) {
                    Object kind=trackType.get(source);
                    if(CAMERA_TRACKS.contains(id.invoke(kind))) continue;
                    Object dest=newTrack.newInstance(kind);
                    enabled.setBoolean(dest,enabled.getBoolean(source));
                    title.set(dest,title.get(source));
                    colour.setInt(dest,colour.getInt(source));
                    var map=keyMap(dest);
                    for(var entry:keyMap(source).entrySet()) map.put(entry.getKey(),copy.invoke(entry.getValue()));
                    output.add(dest);
                }
            }

            @SuppressWarnings("unchecked")
            private Object view(Object active,Object frame,Shot shot,String name,MulticamView angle)
                    throws ReflectiveOperationException {
                Object result=newScene.newInstance(name);
                start.setInt(result,shot.start());
                end.setInt(result,shot.end());
                List<Object> output=(List<Object>)tracks.get(result);
                Object follow=newTrack.newInstance(type.invoke(frame));
                enabled.setBoolean(follow,true);
                var map=keyMap(follow);
                for(int t=shot.start();t<=shot.end();t+=angle.spacing(choice)) {
                    if(angle.move!=null) {
                        map.put(t,movingKey(frame,angle.move,shot,t));
                    } else {
                        var mount=switch(angle) {
                            case LEFT -> FlashbackAircraftCamera.LEFT_WING;
                            case RIGHT -> FlashbackAircraftCamera.RIGHT_WING;
                            case COCKPIT -> FlashbackAircraftCamera.COCKPIT;
                            default -> throw new IllegalArgumentException("Unknown mount "+angle);
                        };
                        Object next=copy.invoke(frame);
                        FlashbackAircraftCamera.writePreset(next,mount,0);
                        interpolate.invoke(next,hold);
                        map.put(t,next);
                    }
                }
                output.add(follow);
                Object lens=fov.newInstance(angle.fov);
                interpolate.invoke(lens,hold);
                Object zoom=newTrack.newInstance(type.invoke(lens));
                enabled.setBoolean(zoom,true);
                keyMap(zoom).put(shot.start(),lens);
                int lead=MulticamView.leadIn(shot.start());
                if(lead<shot.start()) {
                    // Otherwise Flashback renders the free camera until the first key when seeking from earlier.
                    Object before=copy.invoke(map.get(shot.start()));
                    interpolate.invoke(before,hold);
                    map.put(lead,before);
                    keyMap(zoom).put(lead,copy.invoke(lens));
                }
                output.add(zoom);
                copyContext(active,output);
                return result;
            }

            @SuppressWarnings("unchecked")
            private String append(Object editor,long lock,Object active,Object frame,Shot shot,Kind kind,int anchor)
                    throws ReflectiveOperationException {
                List<Object> existing=(List<Object>)scenes.invoke(editor,lock);
                List<String> names=new ArrayList<>();
                for(Object s:existing) names.add((String)name.get(s));
                String prefix=MulticamView.nextPrefix(names);
                String time=String.format(Locale.ROOT," · %02d-%02d.%02d",anchor/1200,anchor/20%60,anchor%20*5);
                // Stage every scene before publishing. No change to the parent, its undo stack or selection.
                List<Object> batch=new ArrayList<>();
                for(var angle:MulticamView.group(choice.mirror(),kind==Kind.TOUCHDOWN)) {
                    String label=prefix+" · "+I18n.get(angle.label)+time;
                    batch.add(view(active,frame,shot,label,angle));
                }
                existing.addAll(batch);
                dirty.invoke(editor);
                return prefix;
            }
        }
    }
}
