---
name: 修改系统设置
description: 打开或修改 Wi-Fi、蓝牙、显示、声音、电池、应用权限等系统设置
app: 设置
---

1. 优先用 open_settings 直接打开对应页面（wifi、bluetooth、display、sound、battery、app_details 等），不要从设置首页一层层点。
2. 不知道某个选项在哪时：打开设置首页，点顶部的搜索框，用 input 搜索选项名称，再点搜索结果。
3. 页面很长时用 scroll_to 按文字查找选项，比反复 scroll 快。
4. 开关类选项点完后看一下开关状态有没有变；有些设置会弹出确认框，按任务要求确认。
5. 有 shell 时，亮度、Wi-Fi、蓝牙等也可以用命令改（见 shell 说明），通常更可靠。
6. 不要改锁屏、账号、无障碍相关的设置，除非任务明确要求。
