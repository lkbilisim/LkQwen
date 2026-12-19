package com.lodoskent.lkqwen;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

public final class WakeTokensSelfTest {
    public static void main(String[] args)throws Exception{
        String actual=WakeTokens.keywords("Hey Mehir",Files.newBufferedReader(Path.of(args[0]),StandardCharsets.UTF_8));
        String[] expected={
            "▁he y ▁me h ir","▁he y ▁me hi r","▁he y ▁ me h ir","▁he y ▁ me hi r","▁he y ▁me h i r",
            "▁ h e y ▁me h ir","▁ h e y ▁me hi r","▁he y ▁ m e h ir","▁he y ▁ m e hi r","▁he y ▁ me h i r",
            "▁ h e y ▁ me h ir","▁ h e y ▁ me hi r","▁ h e y ▁me h i r","▁he y ▁ m e h i r","▁ h e y ▁ m e h ir","▁ h e y ▁ m e hi r"
        };
        StringBuilder want=new StringBuilder();for(String item:expected)want.append(item).append(" @wake\n");
        if(!actual.equals(want.toString()))throw new AssertionError("Native runtime keywords differ from verified test:\n"+actual);
        System.out.println("WakeTokens: Android encoding identical to tested native keywords");
    }
}
