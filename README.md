# Runic Well

Minecraft 1.21.1 / NeoForge mod using Kotlin for Forge.
Mejiro Core is included as the `libs/mejiro-core` submodule and connected through a Gradle composite build.
After cloning, initialize it with `git submodule update --init --recursive`.

Patchouli is required at runtime; KubeJS and JEI are optional. The development
runtime includes KubeJS, its required Rhino dependency, and JEI. These mods are
resolved from Curse Maven.

## Runic Well

Build these six layers from bottom to top (`_` is unrestricted, `.` is air):

```text
_ B _     _ B _     L B L     W _ W     F F F     S S S
B B B     B WA B    B . B     W . W     _ C _     S P S
_ B _     _ B _     L CB BR   W _ W     F F F     S S S
```

`B`: stone bricks; `WA`: water; `L`: any log; `W`: stone brick wall;
`F`: any wooden fence; `CB`: chiseled stone bricks; `BR`: barrel; `C`: chain;
`S`: bottom wooden slab; `P`: any wooden planks. The structure can face any
horizontal direction. Use an item in the `runicwell:activation_items` tag
(an echo shard by default) on the chiseled stone bricks to activate it. One
item is consumed outside creative mode. Activation is disabled in the End,
where a vanilla end gateway would otherwise generate an exit automatically.
Activation is blocked while any player or mob is within the structure. The
water becomes a non-teleporting, beamless gateway; the center of the third and
fourth layers becomes transparent barrier blocks. Enchantment-table particles
and vault ambient sounds mark the active well.
The barrel drops its contents and becomes the Runic Well interface. Select a
recipe on the left, then place the matching ingredients in the four input slots.
Processing repeats while ingredients and output space are available. Missing
ingredients reset progress; a full or incompatible output pauses it. Changing
recipes drops the input items and resets progress. Breaking a required block
deactivates the well, dropping its input and output and restoring the gateway
to water and the special barrel to an empty barrel.
Hoppers insert matching ingredients from above or the sides into their
corresponding recipe slots, and extract the result from below. Each completed
operation plays the bucket-filling sound.
Run `.\gradlew.bat runGameTestServer` to exercise the structure in a test world.

### KubeJS

The bundled example converts two iron ingots and one plank into one gold ingot
in 200 ticks. Recipes can also be added, removed, or replaced by KubeJS server
scripts using the normal `ServerEvents.recipes` event:

```js
ServerEvents.recipes(event => {
  event.remove({ id: 'runicwell:example' })
  event.custom({
    type: 'runicwell:well',
    ingredients: [
      { ingredient: { item: 'minecraft:iron_ingot' }, count: 2 },
      { ingredient: { tag: 'minecraft:planks' }, count: 1 }
    ],
    result: { id: 'minecraft:gold_ingot', count: 1 },
    time: 200
  }).id('example:well_recipe')
})

ServerEvents.tags('item', event => {
  event.removeAll('runicwell:activation_items')
  event.add('runicwell:activation_items', 'minecraft:amethyst_shard')
})
```

Recipes accept one to four ordered ingredients; each count is 1–64 and `time`
is a positive number of game ticks. The output must fit in one stack. Ingredient
tags display a rotating preview of matching items. Use `/reload` after editing
server scripts; reloaded or removed recipes reset progress and drop affected
inputs. These formats also work in data packs without KubeJS.
When JEI is installed, Runic Well recipes appear in their own recipe category.

### Well Bottom Ruins

Hold the Shadow-Banishing Lantern and right-click the barrier at the center of
the fourth layer of an active Runic Well to enter the empty Well Bottom Ruins
dimension. Breaking and placing blocks is disabled there. Each second, one
light charge is consumed from a charged lantern in the player's inventory or
offhand. If no charged lantern is carried, Blindness and Wither II are applied
continuously. During testing, return with a command such as
`/execute in minecraft:overworld run tp @s <x> <y> <z>`.

## Melting Shadow and lantern

The Melting Shadow is a viscous, non-source-forming fluid. Contact applies
Blindness and Wither II. The Shadow-Banishing Lantern opens its
charging screen when used; accepted fuel items are consumed and add light up
to a maximum of 3600.

Lantern fuels are data-driven and can be added, removed, or replaced from
KubeJS with the `runicwell:lantern_fuel` recipe type:

```js
ServerEvents.recipes(event => {
  event.custom({
    type: 'runicwell:lantern_fuel',
    ingredient: { item: 'minecraft:glowstone_dust' },
    amount: 40
  }).id('runicwell:lantern_glowstone_dust')
})
```

By default, glowstone dust adds 40 light and torches add 20. Fuel recipe
amounts must be between 1 and 3600. The built-in fluid bucket and lantern are
available from the Tools & Utilities creative tab.

## Template

Neoforge MDK 1.21.1 using Kotlin and Kotlin DSL
========

A template for developing NeoForge mods using Kotlin for Forge and Gradle Kotlin DSL.

Migrating from Java, Groovy DSL to Kotlin is a huge pain. I decided to make this template so you can build mods right away instead of spending hours to set it up.

## Features

- Kotlin for Forge preconfigured
- Gradle Kotlin DSL (`build.gradle.kts`, `settings.gradle.kts`)
- Ready to use out of the box

This template targets Minecraft 1.21.1 only.
If you need another version, you can either migrate it yourself, follow this template, or use the Kotlin for Forge migration guide as a reference.

> [!NOTE]
> This template is generated from Official Neoforge MDK using NeoGradle, but later I changed it to ModDevGradle
>
> Also because it is not an official template, it potentially contains hidden bugs. Please report it if you find one. Contributions are always welcome.

## Original NeoForge MDK README:

Installation information
=======

This template repository can be directly cloned to get you started with a new
mod. Simply create a new repository cloned from this one, by following the
instructions provided by [GitHub](https://docs.github.com/en/repositories/creating-and-managing-repositories/creating-a-repository-from-a-template).

Once you have your clone, simply open the repository in the IDE of your choice. The usual recommendation for an IDE is either IntelliJ IDEA or Eclipse.

If at any point you are missing libraries in your IDE, or you've run into problems you can
run `gradlew --refresh-dependencies` to refresh the local cache. `gradlew clean` to reset everything 
{this does not affect your code} and then start the process again.

Mapping Names:
============
By default, the MDK is configured to use the official mapping names from Mojang for methods and fields 
in the Minecraft codebase. These names are covered by a specific license. All modders should be aware of this
license. For the latest license text, refer to the mapping file itself, or the reference copy here:
https://github.com/NeoForged/NeoForm/blob/main/Mojang.md

Additional Resources: 
==========
Community Documentation: https://docs.neoforged.net/  
NeoForged Discord: https://discord.neoforged.net/
