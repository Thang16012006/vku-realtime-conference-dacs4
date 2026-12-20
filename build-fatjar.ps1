$ErrorActionPreference = "Stop"
Write-Host ">>> Scanning Java sources..."
$sources = Get-ChildItem -Path "src\main\java" -Recurse -Filter "*.java" | ForEach-Object {
    $rel = Resolve-Path -Relative $_.FullName
    '"' + ($rel.Replace('\', '/')) + '"'
}
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllLines("sources.txt", $sources, $utf8NoBom)

if (Test-Path "target/classes") {
    Remove-Item -Recurse -Force "target/classes"
}
New-Item -ItemType Directory -Force -Path "target/classes" | Out-Null

$flatlaf = "C:\Users\LENOVO\.m2\repository\com\formdev\flatlaf\3.4.1\flatlaf-3.4.1.jar"
$gson = "C:\Users\LENOVO\.m2\repository\com\google\code\gson\gson\2.10.1\gson-2.10.1.jar"
$sqlite = "C:\Users\LENOVO\.m2\repository\org\xerial\sqlite-jdbc\3.45.1.0\sqlite-jdbc-3.45.1.0.jar"
$slf4j = "C:\Users\LENOVO\.m2\repository\org\slf4j\slf4j-api\1.7.36\slf4j-api-1.7.36.jar"
$opencv = "C:\Users\LENOVO\.m2\repository\org\openpnp\opencv\4.9.0-0\opencv-4.9.0-0.jar"

$cp = "$flatlaf;$gson;$sqlite;$slf4j;$opencv"
$javac = "C:\Program Files\Java\jdk-23\bin\javac.exe"
$jar = "C:\Program Files\Java\jdk-23\bin\jar.exe"

Write-Host ">>> Compiling with JDK 23 javac (--release 21 for Windows & Ubuntu compatibility)..."
& $javac --release 21 -encoding UTF-8 -cp $cp -d "target/classes" "@sources.txt"
if ($LASTEXITCODE -ne 0) {
    Remove-Item -Force sources.txt -ErrorAction SilentlyContinue
    throw "Javac compilation failed with exit code $LASTEXITCODE"
}
Remove-Item -Force sources.txt -ErrorAction SilentlyContinue
Write-Host ">>> Compilation successful!"

Write-Host ">>> Staging dependencies (FlatLaf, Gson, SQLite JDBC, SLF4J, OpenCV) for Fat JAR..."
$staging = "target/staging"
if (Test-Path $staging) {
    Remove-Item -Recurse -Force $staging
}
New-Item -ItemType Directory -Force -Path $staging | Out-Null

Push-Location $staging
& $jar -xf $flatlaf
& $jar -xf $gson
& $jar -xf $slf4j
& $jar -xf $sqlite
& $jar -xf $opencv

# Keep Windows x64 + Linux x64 OpenCV natives, prune macOS/ARM/32-bit to keep Fat JAR compact
Remove-Item -Force -Recurse "nu/pattern/opencv/osx", "nu/pattern/opencv/linux/ARMv8", "nu/pattern/opencv/windows/x86_32" -ErrorAction SilentlyContinue

# Remove signature files & conflicting module-info
Remove-Item -Force -Recurse "META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA", "module-info.class" -ErrorAction SilentlyContinue
Pop-Location

Copy-Item -Recurse -Force "target/classes/*" "$staging/"
if (Test-Path "src/main/resources") {
    Copy-Item -Recurse -Force "src/main/resources/*" "$staging/"
}

Write-Host ">>> Building Fat JAR..."
& $jar -c -f "target/vku-online-conference-1.0.0.jar" -e vn.vku.dacs4.server.ServerMain -C $staging .
Copy-Item -Force "target/vku-online-conference-1.0.0.jar" "vku-conference.jar"

Write-Host ">>> BUILD FINISHED SUCCESSFULLY!"
