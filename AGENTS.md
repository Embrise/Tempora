# Tempora 分支与工作树规则

## 开始任务

- `master` 是主分支，只用于合并。禁止直接在 `master` 上开发、修改文件或提交改动。
- 先用 `git worktree list` 确认各工作树的路径和分支，再用 `git status --short --branch` 检查目标工作树。同一任务复用原分支和工作树，保留已有改动。
- 每个新功能、修复或独立任务都从最新的 `master` 创建独立分支和工作树。主仓库旁固定保留 `Tempora-worktrees`，各任务使用唯一的子目录。在主仓库执行 `git worktree add -b <任务分支> ../Tempora-worktrees/<任务名> master`，无需手动复制文件。

## 开发与提交

- 只在本任务的工作树中开发、测试和提交。不得切换其他任务的分支，或在其工作树中修改、暂存、搁置或清理文件。
- 提交前检查差异，清理本次产生的临时文件。提交标题采用 `type(scope): 中文说明`，例如 `docs(worktree): 规范并行任务的工作树管理`。
- 说明验证结果和未验证的部分。检查通过后，若用户尚未明确同意合并本任务分支，主动询问。开发、提交或推送的授权均不代表同意合并。

## 合并与推送

- 仅在用户明确同意合并该分支后执行合并。合并前重新核对最新的 `master`，在任务分支上解决冲突并复测。
- 一次只合并一个任务。在干净、空闲的 `master` 工作树中执行 `git merge --ff-only <任务分支>`。若无法快进，回到任务分支同步最新的 `master` 并重新检查。
- 若主目录正用于其他任务且 `master` 尚未检出，在 `Tempora-worktrees` 下临时检出 `master` 用于合并，收尾后移除该临时工作树。若 `master` 已被占用，等待释放，禁止强制切换。
- 合并和推送分别授权。仅在用户要求推送时推送到自己的仓库 `origin`（`Embrise/Tempora`）。`upstream`（`GTNewHorizons/Tempora`）仅用于获取和对比官方更新。

## 合并后清理

1. 用 `git merge-base --is-ancestor <任务分支> master` 确认任务已合入，再核对工作树路径和分支。始终保留主仓库和 `Tempora-worktrees` 父目录。
2. 在待清理的工作树中执行 `git status --short --ignored`。确认无人使用、无未提交改动，且没有需保留的存档、本地配置或已交付的构建产物。特别检查 `run/`、`saves/`、`addon.local.gradle` 和 `build/libs/`。
3. 退出任务目录，在 `master` 工作树中执行 `git worktree remove <本任务工作树路径>`，成功后再用 `git branch -d <任务分支>` 删除本地任务分支。遇到文件占用、检查未通过或清理失败时，停止清理并说明原因，待问题解决后重试，禁止强删。
