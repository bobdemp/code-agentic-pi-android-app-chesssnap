# Info

```
scripts/build-local.sh debug 
```

```
. .env
cd app
./gradlew --stop
./gradlew clean
./gradlew assembleDebug
./gradlew test            # the planning module's JVM tests — the whole suite
./gradlew :planning:test
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease # app/build/outputs/apk/release/app-release.apk — signed                                                                                                                                                                     
```

Run it

```
emulator -avd <api-37-avd> &
adb wait-for-device
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.chesssnap/.MainActivity
```

---------------------------------------------------------------------------------------------------------------------------

# Loop Notes

## If you need to make changes

Remember if you need to make changes you need to run pi manually (It can't change the loop and run the loop at the same time)

## Run the loop

```
git checkout main && git pull --all --tags -f --prune

gh issue list --state all

./loop.sh 17            # refusal: exit 2, nothing touched
./loop.sh 17 15 16      # the batch: exit 0, three Issue cycles
```

## If you move files around

```
git add --all; git commit -m "Update docs"; git push
git add --all; git commit -m "Repo Reorg"; git push
git add --all; git commit -m "Extra bits"; git push
```

## If you need to reset the repo  

```
git rev-parse main
b7e67ed7603ace6c70f9f745d7780a2dea32baa8


git checkout main
git reset --hard "$BASELINE_SHA"
git push --force-with-lease origin main


for issue in 15 16 17; do
  gh issue reopen "$issue"
done

git status
gh issue list --state all
```

