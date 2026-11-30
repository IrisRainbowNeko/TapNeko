---
name: Send a WeChat message
description: Send a text message to a WeChat contact or group
app: WeChat
---

1. Open WeChat with open_app (its name may be "微信" on the phone). If it isn't on the main screen, press back until you are on the "Chats" (微信) tab.
2. Tap search (the magnifier, top right) and type the contact's or group's name with input.
3. In the results, tap the entry under "Contacts" (联系人) or "Group Chats" (群聊). If there are several people with that name or you are unsure who is meant, ask the user with ask_user; don't guess.
4. Tap the input box at the bottom and type the message with input; the "Send" (发送) button only appears after there is text.
5. Tap "Send" with sensitive set to true. Before sending, check that the recipient and the text match the task.
6. After sending, check that the message appears in the chat, then tell the user with done whom you sent what.
