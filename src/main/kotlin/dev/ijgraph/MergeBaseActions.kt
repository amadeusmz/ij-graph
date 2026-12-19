package dev.ijgraph

import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.vcs.VcsNotifier
import com.intellij.vcs.log.VcsLogDataKeys
import com.intellij.vcs.log.impl.HashImpl
import com.intellij.vcs.log.impl.VcsLogNavigationUtil.jumpToCommit
import com.intellij.vcs.log.ui.VcsLogUiEx
import git4idea.GitBranch
import git4idea.actions.branch.GitSingleBranchAction
import git4idea.branch.GitBrancher
import git4idea.history.GitHistoryUtils
import git4idea.repo.GitRepository

/** Branch menu action working on the merge base of HEAD and the selected branch. */
abstract class MergeBaseAction(text: String) : GitSingleBranchAction({ text }) {
    // every repository has its own merge base, so a branch selected in several repositories at once is not supported
    override fun isEnabledForRef(ref: GitBranch, repositories: List<GitRepository>): Boolean = repositories.size == 1

    protected fun withMergeBase(project: Project, repository: GitRepository, branch: GitBranch, onFound: (String) -> Unit) {
        object : Task.Backgroundable(project, "Finding merge base of HEAD and ${branch.name}") {
            private var mergeBase: String? = null

            override fun run(indicator: ProgressIndicator) {
                mergeBase = GitHistoryUtils.getMergeBase(project, repository.root, "HEAD", branch.fullName)?.rev
            }

            override fun onSuccess() {
                val hash = mergeBase
                if (hash != null) {
                    onFound(hash)
                } else {
                    VcsNotifier.getInstance(project)
                        .notifyWarning("ijgraph.merge.base.not.found", "", "No merge base found for HEAD and ${branch.name}")
                }
            }
        }.queue()
    }
}

/** Selects the merge base in the log. The log itself notifies when its filters hide the commit. */
class FindMergeBaseAction : MergeBaseAction("Find Merge Base with HEAD") {
    override fun updateIfEnabledAndVisible(e: AnActionEvent, project: Project, repositories: List<GitRepository>, reference: GitBranch) {
        // the branches popup shares this menu but has no log to navigate
        e.presentation.isEnabledAndVisible = e.getData(VcsLogDataKeys.VCS_LOG_UI) is VcsLogUiEx
    }

    override fun actionPerformed(e: AnActionEvent, project: Project, repositories: List<GitRepository>, reference: GitBranch) {
        val logUi = e.getData(VcsLogDataKeys.VCS_LOG_UI) as? VcsLogUiEx ?: return
        val repository = repositories.single()
        withMergeBase(project, repository, reference) { hash ->
            logUi.jumpToCommit(HashImpl.build(hash), repository.root, silently = false, focus = true)
        }
    }
}

/** Shows what changed since the merge base, uncommitted changes included. */
class CompareMergeBaseAction : MergeBaseAction("Compare Merge Base with Working Tree") {
    override fun actionPerformed(e: AnActionEvent, project: Project, repositories: List<GitRepository>, reference: GitBranch) {
        withMergeBase(project, repositories.single(), reference) { hash ->
            GitBrancher.getInstance(project).showDiffWithLocal(hash, repositories)
        }
    }
}
