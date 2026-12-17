{ pkgs, ... }:

{
  packages = [ pkgs.git ];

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
