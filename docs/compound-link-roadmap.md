# Compound Display Link Editing Roadmap

## Goals

- Copy and paste compound display link data with Create clipboards.
- Add and delete individual links from the compound link menu.
- Add multiple new targets from an in-world selection mode.
- Keep compound display links compatible with Sable/Aeronautics sublevel behavior where normal Create display links already work.

## Clipboard Rules

- Pasting onto a compound display link is additive.
- Paste adds copied targets, labels/nicknames, and target line settings.
- Source-specific settings are copied only when source types align.
- Existing targets are preserved.
- Duplicate targets are skipped by default.
- Clipboard data must support transfers between normal-world and sublevel targets when the target reference can be resolved.

## Selection Mode Rules

- Add-link mode stays active after adding a target.
- Right-click adds the hovered valid target.
- Shift-right-click exits selection mode.
- Escape, opening another screen, changing held item, moving out of valid range/context, or using incompatible actions should also exit.
- Valid hovered targets should show a green Create outliner selection.
- Use Create-style selection-mode info text and action-bar feedback.

## PR Plan

1. Core link model, serialization helpers, and edit packets.
2. Compound menu controls: delete, history, and add-targets button.
3. Multi-target add-link selection mode.
4. Additive Create clipboard support.
5. Sable/Aeronautics target-reference compatibility.

## Sable/Aeronautics Notes

- Sable already supports normal Create display links; compound links should resolve targets through equivalent semantics.
- Adding targets in and out of sublevels should behave the same way as normal display links.
- Clipboard paste must preserve enough target-reference data to transfer between compound links across sublevel and non-sublevel boundaries.
- Existing `TargetOffset` NBT remains supported for old worlds.
