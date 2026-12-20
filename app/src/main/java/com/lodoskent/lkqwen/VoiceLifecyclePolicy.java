package com.lodoskent.lkqwen;
/** Restart only an explicitly enabled wake service; manual speech is never sticky. */
final class VoiceLifecyclePolicy {
    static boolean restore(boolean enabled,boolean permitted,boolean accepted){return enabled&&permitted&&accepted;}
    static boolean sticky(boolean wake,boolean enabled){return wake&&enabled;}
}
