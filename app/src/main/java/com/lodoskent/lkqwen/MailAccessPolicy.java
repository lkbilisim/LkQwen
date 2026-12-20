package com.lodoskent.lkqwen;

/** Normal commands operate on signed-in phone apps; server authentication is an explicit opt-in. */
final class MailAccessPolicy {
    private MailAccessPolicy(){}
    static boolean useServer(boolean optedIn, boolean configured, boolean accepted){
        return optedIn&&configured&&accepted;
    }
    static boolean matches(TaskIntent request,InboxSources.App app){
        boolean mail=request.kind==TaskIntent.Kind.MAIL||request.kind==TaskIntent.Kind.GMAIL_BOX;
        return (request.kind==TaskIntent.Kind.INBOX_ALL||app.mail==mail)&&request.acceptsProvider(app.provider);
    }
}
