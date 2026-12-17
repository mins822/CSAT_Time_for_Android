package com.example.ui.features.group

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.components.EditGroupDialog
import com.example.ui.features.common.StandaloneFeatureSurface
import com.example.ui.screens.GroupManagementScreen
import com.example.ui.viewmodel.SoundViewModel

/**
 * 타종/예약 그룹 관리 공통 기능 화면.
 *
 * - [com.example.MainActivity] 그룹 관리 탭과 독립 [com.mins822.csattime.group.GroupManagementActivity]가
 *   동일한 [GroupManagementScreen] Compose 컴포넌트를 공유합니다.
 */
@Composable
fun GroupManagementFeatureScreen(
    groups: List<SoundGroup>,
    schedules: List<SoundSchedule>,
    onToggleGroup: (SoundGroup) -> Unit,
    onClickEditGroup: (SoundGroup) -> Unit,
    onClickAddGroup: () -> Unit,
    onDeleteGroup: (SoundGroup) -> Unit,
    onDeleteGroupOnly: (SoundGroup) -> Unit = onDeleteGroup,
    onDeleteGroupAndSchedules: (SoundGroup) -> Unit = onDeleteGroup,
    modifier: Modifier = Modifier
) {
    GroupManagementScreen(
        groups = groups,
        schedules = schedules,
        onToggleGroup = onToggleGroup,
        onClickEditGroup = onClickEditGroup,
        onClickAddGroup = onClickAddGroup,
        onDeleteGroup = onDeleteGroup,
        onDeleteGroupOnly = onDeleteGroupOnly,
        onDeleteGroupAndSchedules = onDeleteGroupAndSchedules,
        modifier = modifier
    )
}

/**
 * 독립 [com.mins822.csattime.group.GroupManagementActivity]에서 실행되는 그룹 관리 화면 래퍼.
 */
@Composable
fun GroupManagementStandaloneScreen(
    soundViewModel: SoundViewModel,
    groupManagementViewModel: GroupManagementViewModel,
    onBack: () -> Unit
) {
    val groups by groupManagementViewModel.groups.collectAsStateWithLifecycle()
    val schedules by groupManagementViewModel.schedules.collectAsStateWithLifecycle()

    var editingGroup by remember { mutableStateOf<SoundGroup?>(null) }
    var showGroupDialog by remember { mutableStateOf(false) }

    StandaloneFeatureSurface(
        soundViewModel = soundViewModel,
        backButtonTestTag = "group_management_standalone_back_btn",
        onBack = onBack
    ) {
        GroupManagementFeatureScreen(
            groups = groups,
            schedules = schedules,
            onToggleGroup = groupManagementViewModel::toggleGroup,
            onClickEditGroup = { group ->
                editingGroup = group
                showGroupDialog = true
            },
            onClickAddGroup = {
                editingGroup = null
                showGroupDialog = true
            },
            onDeleteGroup = groupManagementViewModel::deleteGroup,
            onDeleteGroupOnly = groupManagementViewModel::deleteGroupOnly,
            onDeleteGroupAndSchedules = groupManagementViewModel::deleteGroupAndSchedules
        )
    }

    if (showGroupDialog) {
        val filteredSchedules = editingGroup?.let { g ->
            schedules.filter { it.groupId == g.id }
        } ?: emptyList()

        EditGroupDialog(
            group = editingGroup,
            groupSchedules = filteredSchedules,
            onSave = { savedGroup, schedulesToSync ->
                soundViewModel.saveGroup(savedGroup, schedulesToSync)
                showGroupDialog = false
            },
            onDelete = { groupToDelete ->
                groupManagementViewModel.deleteGroup(groupToDelete)
                showGroupDialog = false
            },
            onDismiss = { showGroupDialog = false }
        )
    }
}
