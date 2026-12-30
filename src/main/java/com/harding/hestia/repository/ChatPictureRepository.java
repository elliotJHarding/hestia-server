package com.harding.hestia.repository;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatPicture;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChatPictureRepository extends JpaRepository<ChatPicture, UUID> {

    /** A picture without its bytes. The app reads a waiting chat each second, and must not load the pictures each time. */
    record PictureOfMessage(Long messageId, UUID pictureId) {
    }

    @Query("""
            select new com.harding.hestia.repository.ChatPictureRepository$PictureOfMessage(p.message.id, p.id)
            from ChatPicture p
            where p.message.conversation = :conversation
            order by p.message.id, p.position""")
    List<PictureOfMessage> findPicturesIn(ChatConversation conversation);

    Optional<ChatPicture> findByIdAndMessage_Conversation_IdAndMessage_Conversation_Owner(UUID id, UUID conversationId, AppUser owner);

    Optional<ChatPicture> findByIdAndMessage_Conversation_Owner_FamilyGroup_Uuid(UUID id, UUID householdId);
}
