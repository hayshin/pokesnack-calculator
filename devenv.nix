{ pkgs, ... }:

{
  packages = [ pkgs.git ];

  languages.java = {
    enable = true;
    jdk.package = pkgs.jdk21;
  };

  scripts = {
    build.exec = "./gradlew build";
    test.exec = "./gradlew test";
    run-client.exec = "./gradlew runClient";
  };

  enterShell = ''
    java -version 2>&1 | head -1
  '';

  enterTest = ''
    ./gradlew test
  '';
}
