# Car picture

Each car in the app shows a drawing of it. All drawings have the same style, so that the Cars screen looks like one set.

## Steps

1. Read the car with `hestia__list_vehicles`. You need its id, name (make and model), year and colour. If the colour is not known, do not draw it: tell the member that you need the colour.
2. Call `image_generate` with these settings:
   - model: `openai/gpt-image-1.5`
   - background: `transparent`
   - outputFormat: `png`
   - quality: `medium`
   - prompt: "Flat vector illustration of a {colour} {year} {name}, side view facing left, simple shapes, calm muted colours, soft shadow under the wheels, no text, no number plate, transparent background, the car fills the width". Put in the car's colour, year and name. Do not add other words.
3. The picture is made in the background. When it is ready, call `hestia_attach_picture` with the car's id and the picture's path, exactly as you see it.
4. Tell the member in one short line that the picture is on the car. Do not send the picture in the chat.

If `image_generate` or `hestia_attach_picture` fails, say so in one short line. Do not try more than once.
