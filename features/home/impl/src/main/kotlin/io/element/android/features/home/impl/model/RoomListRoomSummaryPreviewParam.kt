/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.model

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.preview.LAST_MESSAGE
import io.element.android.libraries.designsystem.preview.ROOM_NAME
import io.element.android.libraries.designsystem.preview.USER_NAME_ALICE
import io.element.android.libraries.designsystem.preview.USER_NAME_BOB
import io.element.android.libraries.matrix.api.core.BridgeNetwork
import io.element.android.libraries.matrix.api.core.RoomAlias
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.notification.CallIntent
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.user.DisplayedStatus
import io.element.android.libraries.matrix.ui.messages.MediaSummaryType
import io.element.android.libraries.matrix.ui.model.InviteSender
import io.element.android.libraries.matrix.ui.model.avatarBadge
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList

open class RoomListRoomSummaryPreviewParam : PreviewParameterProvider<RoomListRoomSummary> {
    override val values: Sequence<RoomListRoomSummary>
        get() = sequenceOf(
            listOf(
                aRoomListRoomSummary(displayType = RoomSummaryDisplayType.PLACEHOLDER),
                aRoomListRoomSummary(),
                aRoomListRoomSummary(name = null),
                aRoomListRoomSummary(latestEvent = LatestEvent.None),
                aRoomListRoomSummary(
                    name = "A very long room name that should be truncated",
                    latestEvent = LatestEvent.Synced(
                        "Lorem ipsum dolor sit amet, consectetur adipiscing elit, sed do eiusmod tempor incididunt" +
                            " ut labore et dolore magna aliqua. Ut enim ad minim veniam, quis nostrud exercitation ullamco laboris nisi ut aliquip ex ea com" +
                            "modo consequat. Duis aute irure dolor in reprehenderit in voluptate velit esse cillum dolore eu fugiat nulla pariatur."
                    ),
                    timestamp = "yesterday",
                    numberOfUnreadMessages = 1,
                ),
            ),
            listOf(false, true).map { hasCall ->
                listOf(
                    RoomNotificationMode.ALL_MESSAGES,
                    RoomNotificationMode.MENTIONS_AND_KEYWORDS_ONLY,
                    RoomNotificationMode.MUTE,
                ).map { roomNotificationMode ->
                    listOf(
                        aRoomListRoomSummary(
                            name = roomNotificationMode.name,
                            latestEvent = LatestEvent.Synced("No activity" + if (hasCall) ", call" else ""),
                            notificationMode = roomNotificationMode,
                            numberOfUnreadMessages = 0,
                            numberOfUnreadMentions = 0,
                            hasRoomCall = hasCall,
                        ),
                        aRoomListRoomSummary(
                            name = roomNotificationMode.name,
                            latestEvent = LatestEvent.Synced("New messages" + if (hasCall) ", call" else ""),
                            notificationMode = roomNotificationMode,
                            numberOfUnreadMessages = 1,
                            numberOfUnreadMentions = 0,
                            hasRoomCall = hasCall,
                        ),
                        aRoomListRoomSummary(
                            name = roomNotificationMode.name,
                            latestEvent = LatestEvent.Synced("New messages, mentions" + if (hasCall) ", call" else ""),
                            notificationMode = roomNotificationMode,
                            numberOfUnreadMessages = 1,
                            numberOfUnreadMentions = 1,
                            hasRoomCall = hasCall,
                        ),
                        aRoomListRoomSummary(
                            name = roomNotificationMode.name,
                            latestEvent = LatestEvent.Synced("New mentions" + if (hasCall) ", call" else ""),
                            notificationMode = roomNotificationMode,
                            numberOfUnreadMessages = 0,
                            numberOfUnreadMentions = 1,
                            hasRoomCall = hasCall,
                        ),
                        aRoomListRoomSummary(
                            name = roomNotificationMode.name,
                            latestEvent = LatestEvent.Synced("New notifications" + if (hasCall) ", call" else ""),
                            notificationMode = roomNotificationMode,
                            numberOfUnreadMessages = 0,
                            numberOfUnreadMentions = 0,
                            numberOfUnreadNotifications = 1,
                            hasRoomCall = hasCall,
                        ),
                        aRoomListRoomSummary(
                            name = roomNotificationMode.name,
                            latestEvent = LatestEvent.Synced("New notifications" + if (hasCall) ", call" else ""),
                            notificationMode = roomNotificationMode,
                            numberOfUnreadMessages = 0,
                            numberOfUnreadMentions = 0,
                            numberOfUnreadNotifications = 100,
                            hasRoomCall = hasCall,
                        ),
                    )
                }.flatten()
            }.flatten(),
            listOf(
                aRoomListRoomSummary(
                    displayType = RoomSummaryDisplayType.INVITE,
                    inviteSender = anInviteSender(
                        userId = UserId("@alice:matrix.org"),
                        displayName = USER_NAME_ALICE,
                    ),
                    canonicalAlias = RoomAlias("#alias:matrix.org"),
                ),
                aRoomListRoomSummary(
                    name = USER_NAME_BOB,
                    displayType = RoomSummaryDisplayType.INVITE,
                    inviteSender = anInviteSender(
                        userId = UserId("@bob:matrix.org"),
                        displayName = USER_NAME_BOB,
                    ),
                    isDm = true,
                ),
                aRoomListRoomSummary(
                    name = null,
                    displayType = RoomSummaryDisplayType.INVITE,
                    inviteSender = anInviteSender(
                        userId = UserId("@bob:matrix.org"),
                        displayName = USER_NAME_BOB,
                    ),
                ),
                aRoomListRoomSummary(
                    name = "A space invite",
                    displayType = RoomSummaryDisplayType.INVITE,
                    inviteSender = anInviteSender(
                        userId = UserId("@bob:matrix.org"),
                        displayName = USER_NAME_BOB,
                    ),
                    isSpace = true
                ),
                aRoomListRoomSummary(
                    name = "A knocked room",
                    displayType = RoomSummaryDisplayType.KNOCKED,
                ),
                aRoomListRoomSummary(
                    name = "A knocked room with alias",
                    canonicalAlias = RoomAlias("#knockable:matrix.org"),
                    displayType = RoomSummaryDisplayType.KNOCKED,
                ),
                aRoomListRoomSummary(
                    name = "A tombstoned room",
                    displayType = RoomSummaryDisplayType.ROOM,
                    isTombstoned = true,
                )
            ),
            listOf(
                aRoomListRoomSummary(latestEvent = LatestEvent.Sending("A sending message")),
                aRoomListRoomSummary(latestEvent = LatestEvent.Error),
            ),
            listOf(
                aRoomListRoomSummary(
                    name = "Active voice call",
                    latestEvent = LatestEvent.Synced("No activity, call"),
                    hasRoomCall = true,
                    activeCallIntent = CallIntent.AUDIO
                ),
            ),
            listOf(
                aRoomListRoomSummary(
                    name = "Marked as unread",
                    latestEvent = LatestEvent.Synced("Manually marked as unread"),
                    isMarkedUnread = true,
                ),
            ),
            BridgeNetwork.entries.map { network ->
                val badge = network.avatarBadge
                aRoomListRoomSummary(
                    name = "Alice",
                    id = "!${network.name.lowercase()}:example.org",
                    avatarData = AvatarData("@alice:example.org", "Alice", size = AvatarSize.RoomListItem, badge = badge),
                    isDm = true,
                )
            },
            listOf(
                aRoomListRoomSummary(
                    name = "Sent message",
                    latestEvent = LatestEvent.Synced("See you tomorrow!", isOwnMessage = true),
                ),
                aRoomListRoomSummary(
                    name = "Received image",
                    latestEvent = LatestEvent.Synced("Image", mediaTypes = persistentSetOf(MediaSummaryType.IMAGE)),
                ),
                aRoomListRoomSummary(
                    name = "Sent image with caption",
                    latestEvent = LatestEvent.Synced(
                        "View from the summit",
                        isOwnMessage = true,
                        mediaTypes = persistentSetOf(MediaSummaryType.IMAGE),
                    ),
                ),
                aRoomListRoomSummary(
                    name = "Received video",
                    latestEvent = LatestEvent.Synced("Video", mediaTypes = persistentSetOf(MediaSummaryType.VIDEO)),
                ),
                aRoomListRoomSummary(
                    name = "Received video with caption",
                    latestEvent = LatestEvent.Synced("First run down the hill", mediaTypes = persistentSetOf(MediaSummaryType.VIDEO)),
                ),
                aRoomListRoomSummary(
                    name = "Sent video",
                    latestEvent = LatestEvent.Synced("Video", isOwnMessage = true, mediaTypes = persistentSetOf(MediaSummaryType.VIDEO)),
                ),
                aRoomListRoomSummary(
                    name = "Sending video",
                    latestEvent = LatestEvent.Sending("Opening night", mediaTypes = persistentSetOf(MediaSummaryType.VIDEO)),
                ),
                aRoomListRoomSummary(
                    name = "Mixed gallery",
                    latestEvent = LatestEvent.Synced(
                        "Weekend highlights",
                        mediaTypes = persistentSetOf(MediaSummaryType.IMAGE, MediaSummaryType.VIDEO),
                    ),
                ),
                aRoomListRoomSummary(
                    name = "Received GIF",
                    latestEvent = LatestEvent.Synced("GIF", mediaTypes = persistentSetOf(MediaSummaryType.GIF)),
                ),
                aRoomListRoomSummary(
                    name = "Received sticker",
                    latestEvent = LatestEvent.Synced("Sticker", mediaTypes = persistentSetOf(MediaSummaryType.STICKER)),
                ),
            ),
            listOf(
                aRoomListRoomSummary(
                    name = "Received file",
                    latestEvent = LatestEvent.Synced("Itinerary.pdf", mediaTypes = persistentSetOf(MediaSummaryType.FILE)),
                ),
                aRoomListRoomSummary(
                    name = "Received contact",
                    avatarData = AvatarData(
                        id = "!messenger:example.org",
                        name = "Messenger",
                        size = AvatarSize.RoomListItem,
                        badge = BridgeNetwork.Messenger.avatarBadge,
                    ),
                    latestEvent = LatestEvent.Synced("Alice", mediaTypes = persistentSetOf(MediaSummaryType.CONTACT)),
                ),
                aRoomListRoomSummary(
                    name = "Discord room with a picture",
                    avatarData = AvatarData(
                        id = "!discord:example.org",
                        name = "Discord",
                        url = "mxc://example.org/discord",
                        size = AvatarSize.RoomListItem,
                        badge = BridgeNetwork.Discord.avatarBadge,
                    ),
                ),
                aRoomListRoomSummary(
                    name = "WhatsApp group",
                    avatarData = AvatarData(
                        id = "!whatsapp:example.org",
                        name = "WhatsApp",
                        size = AvatarSize.RoomListItem,
                        badge = BridgeNetwork.WhatsApp.avatarBadge,
                    ),
                    heroes = listOf("Alice", "Bob", "Carol", "David").map { name ->
                        AvatarData(
                            id = "@${name.lowercase()}:example.org",
                            name = name,
                            url = "mxc://example.org/${name.lowercase()}",
                            size = AvatarSize.RoomListItem,
                        )
                    },
                ),
            ),
            listOf(
                aRoomListRoomSummary(
                    name = "Weekend plans",
                    latestEvent = LatestEvent.Draft("I can bring lunch if we meet at noon."),
                ),
            ),
        ).flatten()
}

internal fun anInviteSender(
    userId: UserId = UserId("@bob:domain"),
    displayName: String = USER_NAME_BOB,
    avatarData: AvatarData = AvatarData(userId.value, displayName, size = AvatarSize.InviteSender),
) = InviteSender(
    userId = userId,
    displayName = displayName,
    avatarData = avatarData,
    membershipChangeReason = null,
)

internal fun aRoomListRoomSummary(
    id: String = "!roomId:domain",
    name: String? = ROOM_NAME,
    numberOfUnreadMessages: Long = 0,
    numberOfUnreadMentions: Long = 0,
    numberOfUnreadNotifications: Long = 0,
    isMarkedUnread: Boolean = false,
    latestEvent: LatestEvent = LatestEvent.Synced(LAST_MESSAGE),
    timestamp: String? = latestEvent.takeIf { it !is LatestEvent.None }?.let { "88:88" },
    notificationMode: RoomNotificationMode? = null,
    hasRoomCall: Boolean = false,
    activeCallIntent: CallIntent? = null,
    avatarData: AvatarData = AvatarData(id, name, size = AvatarSize.RoomListItem),
    isDirect: Boolean = false,
    isDm: Boolean = false,
    isFavorite: Boolean = false,
    inviteSender: InviteSender? = null,
    displayType: RoomSummaryDisplayType = RoomSummaryDisplayType.ROOM,
    canonicalAlias: RoomAlias? = null,
    heroes: List<AvatarData> = emptyList(),
    isTombstoned: Boolean = false,
    isSpace: Boolean = false,
    dmUserStatus: DisplayedStatus? = null,
) = RoomListRoomSummary(
    id = id,
    roomId = RoomId(id),
    name = name,
    numberOfUnreadMessages = numberOfUnreadMessages,
    numberOfUnreadMentions = numberOfUnreadMentions,
    numberOfUnreadNotifications = numberOfUnreadNotifications,
    isMarkedUnread = isMarkedUnread,
    timestamp = timestamp,
    latestEvent = latestEvent,
    avatarData = avatarData,
    userDefinedNotificationMode = notificationMode,
    hasRoomCall = hasRoomCall,
    activeCallIntent = activeCallIntent,
    isDirect = isDirect,
    isDm = isDm,
    isFavorite = isFavorite,
    inviteSender = inviteSender,
    displayType = displayType,
    canonicalAlias = canonicalAlias,
    heroes = heroes.toImmutableList(),
    isTombstoned = isTombstoned,
    isSpace = isSpace,
    dmUserStatus = dmUserStatus,
)
