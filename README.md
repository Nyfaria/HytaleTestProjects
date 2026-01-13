# Hytale Example Plugin

An example project that can build and run plugins for the game Hytale!

> **⚠️ Warning: Early Access**    
> The game Hytale is in early access, and so is this project! Features may be
> incomplete, unstable, or change frequently. Please be patient and understanding as development
> continues.

## Introduction

Currently, Hytale can not load packs from plugins on its own. This is something
the dev team has said they are looking into, but for now we need to load the 
packs and inject them ourselves using a workaround. This branch is based on the
`plugin` branch, but has additional code for loading a pack. You should check
out that branch first if you are not familiar with this template.

## Motivations

Packs are the best way to add new content to the game. Blocks, items, models,
textures, and particles are all best done by packs. By combining packs with
plugins you can enhance this content with custom logic and mechanics.

## PackLoader

PackLoader is a new class included with this template, feel free to copy it or
use it in your own projects. The PackLoader can extract a ZIP file from the 
`/packs/` folder of your plugin jar, and inject it into the game. 

1) Create a PackLoader in your plugin constructor. If you use `PackLoader#init`
the pack will automatically be extracted. Otherwise, you can use 
`PackLoader#extract` to extract the pack when you're ready.
2) During your plugins setup method, call `PackLoader#inject` to inject the
extracted pack.
3) During your plugins shutdown method, call `PackLoader#cleanup` to remove
all the extracted files. This ensures a clean start for the next run.

The pack must be a ZIP file with the `.zip` extension. It must be placed in
`src/main/resources/packs/`.