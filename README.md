# ToA Party Supplies Optimizer

Optimizes **Tombs of Amascut** Helpful Spirit (**Life**, **Chaos**, **Power**) selections across your party using live inventory and supply pouch tracking, active raid invocations, OSRS Main/GIM/Ironman sharing rules, and Spirit #1 -> Spirit #2 lookahead.

## Getting Started

1. Join the same **RuneLite Party** as your teammates (the same party used by Hub Party Panel).
2. View the **ToA Party Board** in the lobby before entering so your Raid Level and active invocations are synced across the party.
3. Play normally — no side-panel interaction is required during the raid.

## Features

- **Auto-Synced Invocations & Supplies**:
  - Automatically reads Raid Level and supply-relevant invocations (**Need Some Help?**, **Need Less Help?**, **No Help Needed**, **Dehydration**, **On a Diet**, **Overly Draining**, **Quiet Prayers**, **Deadly Prayers**) from the ToA Party Board.
  - Tracks inventory supplies and your ToA Supplies pouch automatically, highlighting the pouch in amber (`SYNC`) if opening it is needed to confirm exact contents.
- **Account-Aware Sharing (Main / GIM / Ironman)**:
  - Automatically detects Main, Group Ironman (matching your GIM group name), and Ironman accounts:
    - **Mains** share with Mains and can pick up surplus drops from GIMs and Ironmen.
    - **GIMs** share internally with same-group GIMs and can drop surplus supplies to Mains (never receive from Mains, Ironmen, or other GIM groups).
    - **Ironmen** never receive drops from teammates and can drop surplus supplies to Mains.
- **Helpful Spirit Overlays & Live Recalibration**:
  - As teammates open the Helpful Spirit, a `WAITING ON PARTY` banner tracks scan progress, then highlights your recommended bundle (**Life** = Green, **Chaos** = Orange, **Power** = Cyan).
  - Evaluates **Spirit #1** using Spirit #2 expectation lookahead, and solves **Spirit #2** for the exact group optimum and minimal drop/share plan.
  - Automatically recalibrates if a teammate claims a different bundle.
- **Nexus Drop & Pickup Overlays**:
  - Highlights supplies to withdraw from your pouch (`OUT`) or drop/share from your inventory (`DRP` / `SHR`).
  - Highlights dropped supplies meant for you in green (`PICK UP`) and labels teammates' drops above the item (`For <Name>`).
- **Optional Side Panel & Settings**:
  - Choose between strategy presets (**Balanced (Meta)**, **Max Safety**, **Speed / Max DPS**, **High-Invo Dehydration**), Spirit #1 lookahead style, and Paths 3-4 supply usage.
  - Manually add or edit teammates if you are raiding with friends who do not have the plugin installed.
