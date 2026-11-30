---
name: Arrange home screen icons
description: Add or move app icons on the home screen, put them in a given order, or give some apps a page of their own
app: Launcher
---

1. Use list_apps first to see what is installed. Work-profile apps are listed as "Name [work]"; in the app drawer they are on the "Work" tab and have a briefcase badge.
2. To add an app to the home screen: swipe up on the home screen to open the app drawer, long-press the app's icon and tap "Add to home screen" in the menu. The icon usually goes to the first free cell (the Pixel launcher does this), so adding apps one by one in the wanted order also puts them in that order.
3. To move an icon, use drag: press the center of the icon (hold_ms 600–800), move it to the target cell and release. Holding it at the left or right edge of the screen (end_hold_ms about 1000) turns to the next page; dragging past the right edge of the last page creates a new page.
4. Look at the screen after every one or two moves to check the positions; don't drag many icons blindly in a row. The long-press menu moves with the icon, so always tap the elements on the current screen.
5. Never drop an icon on the "Uninstall" or "Remove" area at the top. Don't use uiautomator via shell to find coordinates (it disconnects TapNeko).
6. Before finishing, go back to the home screen, check each page, and tell the user what is on each page now.
