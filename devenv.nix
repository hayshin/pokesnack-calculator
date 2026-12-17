{ pkgs, lib, ... }:

{
  packages = [ pkgs.git ];

  # LWJGL dlopen()s these at runtime; NixOS has no global library path.
  env.LD_LIBRARY_PATH = lib.makeLibraryPath (with pkgs; [
    libGL
    glfw
    xorg.libX11
    xorg.libXcursor
    xorg.libXext
    xorg.libXrandr
    xorg.libXxf86vm
    libpulseaudio
    openal
    flite
    udev
  ]) + ":/run/opengl-driver/lib";

  languages.java = {
    enable = true;
    jdk.package = pkgs.jdk21;
  };

  scripts = {
    build.exec = "bash ./gradlew build";
    test.exec = "bash ./gradlew test";
    run-client.exec = "bash ./gradlew runClient";
  };

  enterShell = ''
    java -version 2>&1 | head -1
  '';

  enterTest = ''
    bash ./gradlew test
  '';
}
