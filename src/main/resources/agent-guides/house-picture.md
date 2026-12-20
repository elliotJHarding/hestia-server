# House picture

The House screen shows a drawing of the house, in the same style as the car drawings. You draw it from the Google Street View photo of the address.

## Steps

1. Read the house with `hestia__get_house`. If it has no address, do not draw it: tell the member that you need the address.
2. Call `hestia_street_view`. It saves the Street View photo of the address in your workspace, and gives its path. If Google has no photo, tell the member in one short line, and stop.
3. Call `image_generate` with these settings:
   - image: the path that `hestia_street_view` gave, exactly as it gave it
   - model: `openai/gpt-image-1.5`
   - background: `transparent`
   - outputFormat: `png`
   - quality: `medium`
   - prompt: "Flat vector illustration of the house in the middle of this photo, front view, in the style of a simple app icon illustration: flat colour areas, no brick or tile texture, few details, calm muted colours. Keep its shape, roof, chimneys, windows, bay windows and door as in the photo, and its wall and roof colours. Soft shadow at the base. No text, no cars, no people, no garden, no street, no neighbouring houses. Transparent background. The house is centred with a small margin on all sides."
   - If the house is one of a pair or in a terrace, and the member said which part is theirs, add that to the end of the prompt, like "Draw only the left half of the pair." Do not add other words.
4. The picture is made in the background. When it is ready, call `hestia_attach_picture` with `house: true` and the picture's path, exactly as you see it.
5. Tell the member in one short line that the picture is on the house. Do not send the picture or the photo in the chat.

If `hestia_street_view`, `image_generate` or `hestia_attach_picture` fails, say so in one short line. Do not try more than once.
