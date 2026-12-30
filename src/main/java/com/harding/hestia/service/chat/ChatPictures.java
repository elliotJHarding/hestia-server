package com.harding.hestia.service.chat;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatMessage;
import com.harding.hestia.entity.chat.ChatPicture;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.ChatPictureRepository;
import com.harding.hestia.repository.ChatPictureRepository.PictureOfMessage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;

/**
 * The pictures that members send in chats. The A2A channel to the agent carries text only, so the message names each
 * picture by its id, and the agent looks at it with the view_chat_picture tool.
 */
@Service
public class ChatPictures {

    private final ChatPictureRepository pictures;

    public ChatPictures(ChatPictureRepository pictures) {
        this.pictures = pictures;
    }

    /** Keeps the photos with the message. Returns the words that tell the agent about them, or none for no photos. */
    @Transactional
    public String attach(ChatMessage message, List<Photo> photos) {
        if (photos.isEmpty()) {
            return "";
        }
        String ids = IntStream.range(0, photos.size())
                .mapToObj(position -> new ChatPicture(message, position, photos.get(position).jpeg()))
                .map(pictures::save)
                .map(picture -> picture.getId().toString())
                .collect(joining(", "));
        return "%n%n[Pictures with this message: %d. Look at each one with hestia__view_chat_picture before you reply. Ids: %s]"
                .formatted(photos.size(), ids);
    }

    /** The picture ids of each message in the conversation, by message id. */
    public Map<Long, List<UUID>> of(ChatConversation conversation) {
        return pictures.findPicturesIn(conversation).stream()
                .collect(groupingBy(PictureOfMessage::messageId, mapping(PictureOfMessage::pictureId, toList())));
    }

    @Transactional(readOnly = true)
    public Optional<byte[]> jpegOf(AppUser owner, UUID conversationId, UUID pictureId) {
        return pictures.findByIdAndMessage_Conversation_IdAndMessage_Conversation_Owner(pictureId, conversationId, owner)
                .map(ChatPicture::getJpeg);
    }

    @Transactional(readOnly = true)
    public byte[] jpegForAgent(UUID householdId, UUID pictureId) {
        return pictures.findByIdAndMessage_Conversation_Owner_FamilyGroup_Uuid(pictureId, householdId)
                .map(ChatPicture::getJpeg)
                .orElseThrow(() -> new NoSuchElementException("No picture with the id " + pictureId + "."));
    }
}
